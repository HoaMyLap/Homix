package com.example.smartmanager.minio;

import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.SetBucketPolicyArgs;
import io.minio.http.Method;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class MinioService {

    private final MinioClient minioClient;

    @Value("${minio.bucket-name:smartmanager}")
    private String bucketName;

    @Value("${minio.endpoint:http://127.0.0.1:9020}")
    private String endpoint;

    @Value("${minio.public-endpoint:http://localhost:9020}")
    private String publicEndpoint;

    @Value("${minio.rewrite-presigned-url:false}")
    private boolean rewritePresignedUrl;

    @Value("${minio.access-key:}")
    private String accessKey;

    @Value("${minio.secret-key:}")
    private String secretKey;

    private MinioClient publicSigningClient;

    private static final Set<String> SAFE_DOCUMENT_CONTENT_TYPES = Set.of(
            "application/pdf",
            "text/plain",
            "text/csv",
            "application/json",
            "application/zip",
            "application/x-zip-compressed",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif"
    );

    private static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            ".exe", ".bat", ".cmd", ".sh", ".ps1", ".vbs", ".js", ".mjs", ".cjs",
            ".jsp", ".jspx", ".php", ".phtml", ".html", ".htm", ".xhtml", ".shtml",
            ".mhtml", ".xml", ".svg", ".svgz", ".hta", ".swf", ".jar", ".war"
    );

    @PostConstruct
    public void initBucket() {
        try {
            if (!rewritePresignedUrl
                    && endpoint != null && publicEndpoint != null
                    && !normalizeBaseUrl(endpoint).equalsIgnoreCase(normalizeBaseUrl(publicEndpoint))
                    && accessKey != null && !accessKey.isBlank()) {
                this.publicSigningClient = MinioClient.builder()
                        .endpoint(normalizeBaseUrl(publicEndpoint))
                        .credentials(accessKey, secretKey)
                        .region("us-east-1")
                        .build();
            }

            boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!found) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("Đã tạo mới MinIO bucket: {}", bucketName);
            }

            // Chỉ cho phép đọc trực tiếp thư mục ảnh đại diện (images/*), thư mục tài liệu (documents/*) ở chế độ Private
            String policyJson = """
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Effect": "Allow",
                      "Principal": {"AWS": ["*"]},
                      "Action": ["s3:GetObject"],
                      "Resource": ["arn:aws:s3:::%s/images/*"]
                    }
                  ]
                }
                """.formatted(bucketName);

            minioClient.setBucketPolicy(
                    SetBucketPolicyArgs.builder()
                            .bucket(bucketName)
                            .config(policyJson)
                            .build()
            );
            log.info("Đã thiết lập Private Document policy cho MinIO bucket: {}", bucketName);
        } catch (Exception e) {
            log.error("Lỗi khi khởi tạo MinIO bucket: {}", e.getMessage());
        }
    }

    private String normalizeBaseUrl(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    /**
     * Phát hiện định dạng ảnh thật từ magic bytes (không tin tưởng Content-Type client gửi).
     */
    private String detectImageContentType(byte[] header) {
        if (header == null || header.length < 4) return null;
        // JPEG: FF D8 FF
        if ((header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (header.length >= 8
                && (header[0] & 0xFF) == 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A) {
            return "image/png";
        }
        // GIF: GIF87a / GIF89a
        if (header.length >= 6 && header[0] == 'G' && header[1] == 'I' && header[2] == 'F' && header[3] == '8') {
            return "image/gif";
        }
        // WEBP: RIFF....WEBP
        if (header.length >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    /**
     * Tải ảnh lên MinIO (kiểm tra magic bytes thực tế, chống giả mạo Content-Type)
     */
    public String uploadImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File ảnh tải lên không được để trống");
        }
        try {
            byte[] bytes = file.getBytes();
            String detectedType = detectImageContentType(bytes);
            if (detectedType == null) {
                throw new IllegalArgumentException("Định dạng ảnh không hợp lệ. Chỉ chấp nhận file ảnh thực tế JPEG, PNG, WEBP, GIF.");
            }
            return uploadBytes(bytes, file.getOriginalFilename(), detectedType, "images/", false);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Lỗi đọc dữ liệu ảnh: {}", e.getMessage());
            throw new RuntimeException("Tải ảnh lên thất bại: " + e.getMessage());
        }
    }

    /**
     * Tải tài liệu/file lên MinIO ở chế độ Private và trả về Presigned URL
     */
    public String uploadFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File tải lên không được để trống");
        }
        String rawType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT).trim() : "";
        String safeType = SAFE_DOCUMENT_CONTENT_TYPES.contains(rawType) ? rawType : "application/octet-stream";
        try {
            return uploadBytes(file.getBytes(), file.getOriginalFilename(), safeType, "documents/", true);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Lỗi tải file lên MinIO: {}", e.getMessage());
            throw new RuntimeException("Tải file lên MinIO thất bại: " + e.getMessage());
        }
    }

    /**
     * Trích xuất và kiểm tra an toàn objectKey trong thư mục documents/ (chống path traversal).
     */
    public String extractSafeDocumentKey(String storedUrlOrObjectName) {
        if (storedUrlOrObjectName == null || storedUrlOrObjectName.isBlank()) {
            return null;
        }
        String raw = storedUrlOrObjectName.trim();
        int qIdx = raw.indexOf('?');
        String withoutQuery = qIdx >= 0 ? raw.substring(0, qIdx) : raw;
        String decoded;
        try {
            decoded = URLDecoder.decode(withoutQuery, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
        if (decoded.contains("..") || decoded.contains("\\")) {
            return null;
        }
        int docIdx = decoded.indexOf("documents/");
        if (docIdx < 0) {
            return null;
        }
        String objectKey = decoded.substring(docIdx);
        if (!objectKey.startsWith("documents/") || objectKey.length() <= "documents/".length()) {
            return null;
        }
        return objectKey;
    }

    /**
     * Sinh liên kết tải tài liệu có chữ ký bảo mật (Presigned URL) với thời hạn hiệu lực
     */
    public String generatePresignedDownloadUrl(String objectName, int expiryMinutes) {
        try {
            MinioClient signer = (publicSigningClient != null && !rewritePresignedUrl) ? publicSigningClient : minioClient;
            GetPresignedObjectUrlArgs.Builder builder = GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucketName)
                    .object(objectName)
                    .expiry(expiryMinutes, TimeUnit.MINUTES);

            if (objectName != null && objectName.startsWith("documents/")) {
                builder.extraQueryParams(Map.of("response-content-disposition", "attachment"));
            }

            String url = signer.getPresignedObjectUrl(builder.build());
            if (rewritePresignedUrl && endpoint != null && publicEndpoint != null) {
                String normalizedEndpoint = normalizeBaseUrl(endpoint);
                String normalizedPublic = normalizeBaseUrl(publicEndpoint);
                if (url.startsWith(normalizedEndpoint)) {
                    url = normalizedPublic + url.substring(normalizedEndpoint.length());
                }
            }
            return url;
        } catch (Exception e) {
            log.error("Lỗi tạo Presigned URL cho {}: {}", objectName, e.getMessage());
            return normalizeBaseUrl(publicEndpoint) + "/" + bucketName + "/" + objectName;
        }
    }

    /**
     * Tự động trích xuất objectName từ URL đã lưu (hoặc key) và cấp mới Presigned URL nếu thuộc thư mục private documents/
     */
    public String refreshPresignedUrlIfNeeded(String storedUrlOrObjectName) {
        if (storedUrlOrObjectName == null || storedUrlOrObjectName.isBlank()) {
            return storedUrlOrObjectName;
        }
        String objectKey = extractSafeDocumentKey(storedUrlOrObjectName);
        if (objectKey != null) {
            return generatePresignedDownloadUrl(objectKey, 60);
        }
        return storedUrlOrObjectName;
    }

    /**
     * Xóa object khỏi MinIO khi bản ghi tệp tin bị xóa trong cơ sở dữ liệu.
     */
    public void deleteObjectByUrl(String storedUrlOrObjectName) {
        if (storedUrlOrObjectName == null || storedUrlOrObjectName.isBlank()) {
            return;
        }
        try {
            String objectKey = extractSafeDocumentKey(storedUrlOrObjectName);
            if (objectKey == null) {
                String raw = storedUrlOrObjectName.trim();
                int qIdx = raw.indexOf('?');
                String withoutQuery = qIdx >= 0 ? raw.substring(0, qIdx) : raw;
                int imgIdx = withoutQuery.indexOf("images/");
                if (imgIdx >= 0) {
                    objectKey = URLDecoder.decode(withoutQuery.substring(imgIdx), StandardCharsets.UTF_8);
                }
            }
            if (objectKey != null && !objectKey.contains("..")) {
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(bucketName)
                                .object(objectKey)
                                .build()
                );
            }
        } catch (Exception e) {
            log.warn("Không thể xóa object trên MinIO ({}): {}", storedUrlOrObjectName, e.getMessage());
        }
    }

    private String uploadBytes(byte[] bytes, String originalName, String contentType, String folder, boolean usePresigned) {
        String originalFilename = originalName != null ? originalName : "file";
        String sanitized = originalFilename
                .replace("..", "")
                .replace("/", "_")
                .replace("\\", "_")
                .replaceAll("[^a-zA-Z0-9._\\-\\p{L}]", "_");

        String lowerName = sanitized.toLowerCase(Locale.ROOT);
        for (String ext : BLOCKED_EXTENSIONS) {
            if (lowerName.endsWith(ext)) {
                throw new IllegalArgumentException("Loại tệp tin " + ext + " bị từ chối vì lý do an toàn bảo mật.");
            }
        }

        try {
            String objectName = folder + UUID.randomUUID() + "_" + sanitized;
            try (InputStream is = new ByteArrayInputStream(bytes)) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucketName)
                                .object(objectName)
                                .stream(is, bytes.length, -1)
                                .contentType(contentType)
                                .build()
                );
            }

            if (usePresigned) {
                return generatePresignedDownloadUrl(objectName, 60);
            }

            String fileUrl = normalizeBaseUrl(publicEndpoint) + "/" + bucketName + "/" + objectName;
            log.info("Tải file lên MinIO thành công! URL: {}", fileUrl);
            return fileUrl;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Lỗi tải file lên MinIO: {}", e.getMessage(), e);
            throw new RuntimeException("Tải file lên MinIO thất bại: " + e.getMessage());
        }
    }
}
