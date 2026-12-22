package com.example.smartmanager.minio;

import com.example.smartmanager.auth.SecurityService;
import com.example.smartmanager.auth.UserPrincipal;
import com.example.smartmanager.chat.ChatMessageEntity;
import com.example.smartmanager.chat.ChatMessageRepository;
import com.example.smartmanager.comments.CommentEntity;
import com.example.smartmanager.comments.CommentRepository;
import com.example.smartmanager.projects.ProjectFileEntity;
import com.example.smartmanager.projects.ProjectFileRepository;
import com.example.smartmanager.tasks.TaskFileEntity;
import com.example.smartmanager.tasks.TaskFileRepository;
import com.example.smartmanager.workspaces.WorkspaceFileEntity;
import com.example.smartmanager.workspaces.WorkspaceFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/upload")
@RequiredArgsConstructor
public class UploadController {

    private final MinioService minioService;
    private final SecurityService securityService;
    private final WorkspaceFileRepository workspaceFileRepository;
    private final ProjectFileRepository projectFileRepository;
    private final TaskFileRepository taskFileRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final CommentRepository commentRepository;

    @PostMapping("/image")
    public ResponseEntity<?> uploadImage(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam("file") MultipartFile file) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để tải ảnh lên."));
        }
        try {
            String imageUrl = minioService.uploadImage(file);
            return ResponseEntity.ok(Map.of(
                "url", imageUrl,
                "uploaderId", userPrincipal.getId()
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/file")
    public ResponseEntity<?> uploadFile(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam("file") MultipartFile file) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để tải tài liệu lên."));
        }
        try {
            String fileUrl = minioService.uploadFile(file);
            return ResponseEntity.ok(Map.of(
                "url", fileUrl,
                "name", file.getOriginalFilename() != null ? file.getOriginalFilename() : "document",
                "size", file.getSize(),
                "type", file.getContentType() != null ? file.getContentType() : "application/octet-stream",
                "uploaderId", userPrincipal.getId()
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/presigned")
    public ResponseEntity<?> getPresignedUrl(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam(value = "objectName", required = false) String objectName,
            @RequestParam(value = "url", required = false) String url) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập để tải tài liệu."));
        }
        String target = (objectName != null && !objectName.isBlank()) ? objectName : url;
        if (target == null || target.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Thiếu tham số objectName hoặc url."));
        }

        String safeKey = minioService.extractSafeDocumentKey(target);
        if (safeKey == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Đường dẫn tài liệu không hợp lệ."));
        }

        UUID userId = UUID.fromString(userPrincipal.getId());
        if (!canAccessDocumentKey(userId, safeKey)) {
            return ResponseEntity.status(403).body(Map.of("error", "Bạn không có quyền truy cập tài liệu này."));
        }

        String signedUrl = minioService.generatePresignedDownloadUrl(safeKey, 60);
        return ResponseEntity.ok(Map.of("url", signedUrl));
    }

    private boolean canAccessDocumentKey(UUID userId, String objectKey) {
        List<WorkspaceFileEntity> wsFiles = workspaceFileRepository.findByUrlContaining(objectKey);
        for (WorkspaceFileEntity f : wsFiles) {
            if (securityService.hasPermission(f.getWorkspaceId(), userId, "WORKSPACE_VIEW")) {
                return true;
            }
        }
        List<ProjectFileEntity> projFiles = projectFileRepository.findByUrlContaining(objectKey);
        for (ProjectFileEntity f : projFiles) {
            if (securityService.hasProjectRoleForUser(f.getProjectId(), userId, "VIEWER")) {
                return true;
            }
        }
        List<TaskFileEntity> taskFiles = taskFileRepository.findByUrlContaining(objectKey);
        for (TaskFileEntity f : taskFiles) {
            if (securityService.hasTaskRole(f.getTaskId().toString(), "VIEWER")) {
                return true;
            }
        }
        List<ChatMessageEntity> chats = chatMessageRepository.findByContentContaining(objectKey);
        for (ChatMessageEntity c : chats) {
            if ("WORKSPACE".equalsIgnoreCase(c.getTargetType())
                    && securityService.hasPermission(c.getTargetId(), userId, "WORKSPACE_VIEW")) {
                return true;
            }
            if ("PROJECT".equalsIgnoreCase(c.getTargetType())
                    && securityService.hasProjectRoleForUser(c.getTargetId(), userId, "VIEWER")) {
                return true;
            }
        }
        List<CommentEntity> comments = commentRepository.findByContentContaining(objectKey);
        for (CommentEntity c : comments) {
            if (securityService.hasTaskRole(c.getTaskId().toString(), "VIEWER")) {
                return true;
            }
        }
        return false;
    }
}
