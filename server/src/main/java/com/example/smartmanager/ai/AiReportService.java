package com.example.smartmanager.ai;

import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiReportService {

    private static final Duration COMPLETED_TTL = Duration.ofMinutes(30);
    private static final Duration RUNNING_TTL = Duration.ofMinutes(5);
    private static final Duration FAILED_TTL = Duration.ofMinutes(3);
    private static final Duration VIEWING_TTL = Duration.ofSeconds(20);
    private static final Duration REQUESTERS_TTL = Duration.ofMinutes(10);

    private final AiService aiService;
    private final StringRedisTemplate redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationService notificationService;
    private final ProjectRepository projectRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ExecutorService reportExecutor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "homix-ai-report-worker");
        t.setDaemon(true);
        return t;
    });

    @PreDestroy
    public void shutdown() {
        reportExecutor.shutdownNow();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReportStatusResponse {
        private String status; // IDLE, RUNNING, COMPLETED, FAILED
        private String projectId;
        private String lang;
        private String summary;
        private String error;
        private String updatedAt;
        private boolean stale;
    }

    private String normalizeLang(String lang) {
        return "en".equalsIgnoreCase(lang) ? "en" : "vi";
    }

    private String stateKey(String projectId, String lang) {
        return "ai_report:state:" + projectId + ":" + normalizeLang(lang);
    }

    private String lockKey(String projectId, String lang) {
        return "ai_report:lock:" + projectId + ":" + normalizeLang(lang);
    }

    private String requestersKey(String projectId, String lang) {
        return "ai_report:requesters:" + projectId + ":" + normalizeLang(lang);
    }

    private String viewingKey(String projectId, String userId) {
        return "ai_report:viewing:" + projectId + ":" + userId;
    }

    public ReportStatusResponse getReportStatus(String projectId, String lang) {
        String normalizedLang = normalizeLang(lang);
        try {
            String json = redisTemplate.opsForValue().get(stateKey(projectId, normalizedLang));
            if (json != null && !json.isBlank()) {
                return objectMapper.readValue(json, ReportStatusResponse.class);
            }
        } catch (Exception e) {
            log.warn("Không thể đọc trạng thái báo cáo AI từ Redis cho project {}: {}", projectId, e.getMessage());
        }
        return new ReportStatusResponse("IDLE", projectId, normalizedLang, null, null, null, false);
    }

    public void setViewingReport(String projectId, String userId, boolean viewing) {
        if (projectId == null || userId == null || userId.isBlank()) return;
        String key = viewingKey(projectId, userId);
        try {
            if (viewing) {
                redisTemplate.opsForValue().set(key, "1", VIEWING_TTL);
            } else {
                redisTemplate.delete(key);
            }
        } catch (Exception e) {
            log.debug("Không thể cập nhật trạng thái xem báo cáo AI trên Redis: {}", e.getMessage());
        }
    }

    public boolean isViewingReport(String projectId, String userId) {
        if (projectId == null || userId == null || userId.isBlank()) return false;
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(viewingKey(projectId, userId)));
        } catch (Exception e) {
            return false;
        }
    }

    public void markProjectReportStale(String projectId) {
        if (projectId == null || projectId.isBlank()) return;
        for (String lang : new String[]{"vi", "en"}) {
            try {
                String key = stateKey(projectId, lang);
                String json = redisTemplate.opsForValue().get(key);
                if (json == null || json.isBlank()) continue;
                ReportStatusResponse state = objectMapper.readValue(json, ReportStatusResponse.class);
                if ("COMPLETED".equals(state.getStatus()) && !state.isStale()) {
                    state.setStale(true);
                    redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(state), COMPLETED_TTL);
                }
            } catch (Exception e) {
                log.debug("Không thể đánh dấu stale cho báo cáo AI project {}: {}", projectId, e.getMessage());
            }
        }
    }

    public ReportStatusResponse startReportGeneration(String projectId, String lang, String userId, boolean force) {
        String normalizedLang = normalizeLang(lang);
        ReportStatusResponse current = getReportStatus(projectId, normalizedLang);

        // Trả kết quả cache ngay nếu đã hoàn tất, còn mới và không ép tạo lại
        if (!force && "COMPLETED".equals(current.getStatus()) && !current.isStale()
                && current.getSummary() != null && !current.getSummary().isBlank()) {
            return current;
        }

        // Ghi nhận người yêu cầu để gửi thông báo nếu họ rời trang trước khi hoàn tất
        addRequester(projectId, normalizedLang, userId);

        // Nếu đang có tiến trình chạy nền rồi thì không khởi tạo thêm job trùng lặp
        if ("RUNNING".equals(current.getStatus()) && isLocked(projectId, normalizedLang)) {
            return current;
        }

        boolean acquiredLock = acquireLock(projectId, normalizedLang);
        if (!acquiredLock) {
            // Một luồng khác vừa giữ khóa ngay trước đó
            ReportStatusResponse latest = getReportStatus(projectId, normalizedLang);
            if ("RUNNING".equals(latest.getStatus())) {
                return latest;
            }
        }

        ReportStatusResponse runningState = new ReportStatusResponse(
                "RUNNING",
                projectId,
                normalizedLang,
                null,
                null,
                LocalDateTime.now().toString(),
                false
        );
        saveState(projectId, normalizedLang, runningState, RUNNING_TTL);

        // Đẩy vào luồng nền thực thi bất đồng bộ (tiếp tục chạy kể cả khi user đóng modal hoặc rời trang)
        reportExecutor.submit(() -> executeReportJob(projectId, normalizedLang));

        return runningState;
    }

    public void executeReportJob(String projectId, String lang) {
        String normalizedLang = normalizeLang(lang);
        try {
            log.info("🤖 [AiReportService] Bắt đầu chạy nền tạo Báo cáo AI cho project={}, lang={}", projectId, normalizedLang);
            String summary = aiService.generateDailyProjectSummary(projectId, normalizedLang);
            String updatedAt = LocalDateTime.now().toString();

            ReportStatusResponse completedState = new ReportStatusResponse(
                    "COMPLETED",
                    projectId,
                    normalizedLang,
                    summary,
                    null,
                    updatedAt,
                    false
            );
            saveState(projectId, normalizedLang, completedState, COMPLETED_TTL);
            releaseLock(projectId, normalizedLang);

            // Phát WebSocket realtime cho mọi client đang mở trang Project
            Map<String, Object> wsPayload = new HashMap<>();
            wsPayload.put("action", "AI_REPORT_COMPLETED");
            wsPayload.put("projectId", projectId);
            wsPayload.put("lang", normalizedLang);
            wsPayload.put("payload", Map.of(
                    "summary", summary,
                    "updatedAt", updatedAt,
                    "lang", normalizedLang
            ));
            safeBroadcast("/topic/projects/" + projectId, wsPayload);

            // Gửi thông báo cho các người dùng đã yêu cầu nhưng hiện KHÔNG đang mở khung báo cáo (đã thoát/chuyển trang)
            notifyRequestersIfAway(projectId, normalizedLang, true, null);

            log.info("✅ [AiReportService] Hoàn tất Báo cáo AI nền cho project={}, lang={}", projectId, normalizedLang);
        } catch (Exception e) {
            String errMsg = e.getMessage() != null && !e.getMessage().isBlank()
                    ? e.getMessage()
                    : ("en".equals(normalizedLang) ? "Failed to generate AI progress report." : "Không thể tạo báo cáo tiến độ AI.");
            log.error("❌ [AiReportService] Tạo Báo cáo AI nền thất bại cho project={}: {}", projectId, errMsg, e);

            ReportStatusResponse failedState = new ReportStatusResponse(
                    "FAILED",
                    projectId,
                    normalizedLang,
                    null,
                    errMsg,
                    LocalDateTime.now().toString(),
                    false
            );
            saveState(projectId, normalizedLang, failedState, FAILED_TTL);
            releaseLock(projectId, normalizedLang);

            Map<String, Object> wsPayload = new HashMap<>();
            wsPayload.put("action", "AI_REPORT_FAILED");
            wsPayload.put("projectId", projectId);
            wsPayload.put("lang", normalizedLang);
            wsPayload.put("error", errMsg);
            safeBroadcast("/topic/projects/" + projectId, wsPayload);

            notifyRequestersIfAway(projectId, normalizedLang, false, errMsg);
        }
    }

    private void notifyRequestersIfAway(String projectId, String lang, boolean success, String errorMessage) {
        Set<String> requesters = popRequesters(projectId, lang);
        if (requesters.isEmpty()) return;

        String projectName = resolveProjectName(projectId);
        UUID projectUuid;
        try {
            projectUuid = UUID.fromString(projectId);
        } catch (IllegalArgumentException e) {
            return;
        }

        boolean isEn = "en".equalsIgnoreCase(lang);
        String title;
        String content;
        if (success) {
            title = isEn ? "AI Progress Report Ready" : "Báo cáo AI đã hoàn thành";
            content = isEn
                    ? "The AI Progress Report & Dashboard for project \"" + projectName + "\" is ready. Click to view now!"
                    : "Báo cáo & Dashboard tiến độ AI cho dự án \"" + projectName + "\" đã sẵn sàng. Nhấn để xem ngay!";
        } else {
            title = isEn ? "AI Progress Report Failed" : "Tạo báo cáo AI thất bại";
            content = isEn
                    ? "Failed to generate AI report for project \"" + projectName + "\": " + errorMessage
                    : "Không thể hoàn thành báo cáo AI cho dự án \"" + projectName + "\": " + errorMessage;
        }

        for (String requesterId : requesters) {
            if (requesterId == null || requesterId.isBlank()) continue;
            if (isViewingReport(projectId, requesterId)) {
                log.debug("Bỏ qua thông báo AI_REPORT vì user {} đang xem trực tiếp báo cáo dự án {}", requesterId, projectId);
                continue;
            }
            try {
                notificationService.createNotificationWithNav(
                        requesterId,
                        title,
                        content,
                        "AI_REPORT",
                        null,
                        projectUuid,
                        null,
                        null
                );
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo AI_REPORT cho user {}: {}", requesterId, ex.getMessage());
            }
        }
    }

    private String resolveProjectName(String projectId) {
        try {
            return projectRepository.findById(UUID.fromString(projectId))
                    .map(ProjectEntity::getName)
                    .orElse("Dự án");
        } catch (Exception e) {
            return "Dự án";
        }
    }

    private void addRequester(String projectId, String lang, String userId) {
        if (userId == null || userId.isBlank()) return;
        try {
            String key = requestersKey(projectId, lang);
            redisTemplate.opsForSet().add(key, userId);
            redisTemplate.expire(key, REQUESTERS_TTL);
        } catch (Exception e) {
            log.debug("Không thể lưu requester vào Redis: {}", e.getMessage());
        }
    }

    private Set<String> popRequesters(String projectId, String lang) {
        try {
            String key = requestersKey(projectId, lang);
            Set<String> members = redisTemplate.opsForSet().members(key);
            redisTemplate.delete(key);
            return members != null ? members : Collections.emptySet();
        } catch (Exception e) {
            log.debug("Không thể đọc requesters từ Redis: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    private boolean acquireLock(String projectId, String lang) {
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey(projectId, lang), "1", RUNNING_TTL);
            return Boolean.TRUE.equals(acquired);
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isLocked(String projectId, String lang) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(lockKey(projectId, lang)));
        } catch (Exception e) {
            return false;
        }
    }

    private void releaseLock(String projectId, String lang) {
        try {
            redisTemplate.delete(lockKey(projectId, lang));
        } catch (Exception e) {
            log.debug("Không thể giải phóng lock báo cáo AI: {}", e.getMessage());
        }
    }

    private void saveState(String projectId, String lang, ReportStatusResponse state, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(stateKey(projectId, lang), objectMapper.writeValueAsString(state), ttl);
        } catch (Exception e) {
            log.warn("Không thể lưu trạng thái báo cáo AI vào Redis: {}", e.getMessage());
        }
    }

    private void safeBroadcast(String destination, Object payload) {
        try {
            messagingTemplate.convertAndSend(destination, payload);
        } catch (Exception e) {
            log.warn("Không thể phát STOMP tới {}: {}", destination, e.getMessage());
        }
    }
}
