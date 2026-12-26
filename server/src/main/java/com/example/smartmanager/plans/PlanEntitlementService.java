package com.example.smartmanager.plans;

import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectFileRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskFileRepository;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceEntity;
import com.example.smartmanager.workspaces.WorkspaceFileRepository;
import com.example.smartmanager.workspaces.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlanEntitlementService {

    public static final String PLAN_FREE = "FREE";
    public static final String PLAN_PRO = "PRO";
    public static final String PLAN_ENTERPRISE = "ENTERPRISE";

    public static final int FREE_MAX_WORKSPACES = 3;
    public static final int FREE_MAX_PROJECTS_PER_WORKSPACE = 5;
    public static final int PRO_AI_DAILY_LIMIT = 30;

    public static final long FREE_STORAGE_BYTES = 500L * 1024L * 1024L;          // 500 MB
    public static final long PRO_STORAGE_BYTES = 10L * 1024L * 1024L * 1024L;    // 10 GB
    public static final long ENTERPRISE_STORAGE_BYTES = 100L * 1024L * 1024L * 1024L; // 100 GB

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final WorkspaceRepository workspaceRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final WorkspaceFileRepository workspaceFileRepository;
    private final ProjectFileRepository projectFileRepository;
    private final TaskFileRepository taskFileRepository;

    @Autowired(required = false)
    @Qualifier("redisTemplate")
    private RedisTemplate<String, Object> redisTemplate;

    public static String normalizePlan(String plan) {
        if (plan == null || plan.isBlank()) {
            return PLAN_FREE;
        }
        String upper = plan.trim().toUpperCase(Locale.ROOT);
        if (PLAN_ENTERPRISE.equals(upper)) return PLAN_ENTERPRISE;
        if (PLAN_PRO.equals(upper)) return PLAN_PRO;
        return PLAN_FREE;
    }

    public static long getStorageLimitBytes(String plan) {
        String normalized = normalizePlan(plan);
        if (PLAN_ENTERPRISE.equals(normalized)) return ENTERPRISE_STORAGE_BYTES;
        if (PLAN_PRO.equals(normalized)) return PRO_STORAGE_BYTES;
        return FREE_STORAGE_BYTES;
    }

    public WorkspaceEntity getWorkspaceOrThrow(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy không gian làm việc."));
    }

    public UUID resolveWorkspaceIdFromProject(UUID projectId) {
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy dự án."));
        return project.getWorkspaceId();
    }

    public UUID resolveWorkspaceIdFromTask(UUID taskId) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy công việc."));
        return resolveWorkspaceIdFromProject(task.getProjectId());
    }

    public String getEffectivePlanForUser(UUID userId) {
        if (userId == null) return PLAN_FREE;
        return userRepository.findById(userId)
                .map(this::getEffectivePlanForUser)
                .orElse(PLAN_FREE);
    }

    public String getEffectivePlanForUser(UserEntity user) {
        if (user == null) return PLAN_FREE;
        if ("ADMIN".equalsIgnoreCase(user.getSystemRole())) {
            return PLAN_ENTERPRISE;
        }
        return normalizePlan(user.getSubscriptionPlan());
    }

    public String getEffectivePlanForWorkspace(UUID workspaceId) {
        WorkspaceEntity ws = getWorkspaceOrThrow(workspaceId);
        return getEffectivePlanForUser(ws.getOwnerId());
    }

    public long calculateStorageUsedByOwner(UUID ownerId) {
        if (ownerId == null) return 0L;
        long wsBytes = safeLong(workspaceFileRepository.sumSizeByWorkspaceOwnerId(ownerId));
        long projBytes = safeLong(projectFileRepository.sumSizeByWorkspaceOwnerId(ownerId));
        long taskBytes = safeLong(taskFileRepository.sumSizeByWorkspaceOwnerId(ownerId));
        return wsBytes + projBytes + taskBytes;
    }

    private long safeLong(Long value) {
        return value != null && value > 0 ? value : 0L;
    }

    private String aiQuotaKey(UUID workspaceId) {
        String day = LocalDate.now(VN_ZONE).format(DAY_FMT);
        return "ai_quota:" + workspaceId + ":" + day;
    }

    public long getAiDailyUsed(UUID workspaceId) {
        if (redisTemplate == null || workspaceId == null) return 0L;
        try {
            Object val = redisTemplate.opsForValue().get(aiQuotaKey(workspaceId));
            if (val == null) return 0L;
            return Long.parseLong(val.toString());
        } catch (Exception e) {
            log.warn("Không thể đọc ai_quota từ Redis cho workspace {}: {}", workspaceId, e.getMessage());
            return 0L;
        }
    }

    public WorkspaceEntitlementsDto getEntitlementsForWorkspace(UUID workspaceId) {
        WorkspaceEntity ws = getWorkspaceOrThrow(workspaceId);
        String plan = getEffectivePlanForUser(ws.getOwnerId());
        boolean isFree = PLAN_FREE.equals(plan);
        boolean isPro = PLAN_PRO.equals(plan);
        boolean isEnt = PLAN_ENTERPRISE.equals(plan);

        long usedAi = getAiDailyUsed(workspaceId);
        int aiLimit = isEnt ? -1 : (isPro ? PRO_AI_DAILY_LIMIT : 0);
        long aiRemaining = isEnt ? -1 : (isPro ? Math.max(0L, PRO_AI_DAILY_LIMIT - usedAi) : 0L);

        return WorkspaceEntitlementsDto.builder()
                .workspaceId(workspaceId.toString())
                .ownerId(ws.getOwnerId() != null ? ws.getOwnerId().toString() : null)
                .plan(plan)
                .maxWorkspaces(isFree ? FREE_MAX_WORKSPACES : -1)
                .maxProjectsPerWorkspace(isFree ? FREE_MAX_PROJECTS_PER_WORKSPACE : -1)
                .canUseAi(!isFree)
                .aiDailyLimit(aiLimit)
                .aiDailyUsed(usedAi)
                .aiDailyRemaining(aiRemaining)
                .canUseExcelAndPdf(!isFree)
                .canUseCustomRbac(isEnt)
                .storageLimitBytes(getStorageLimitBytes(plan))
                .storageUsedBytes(calculateStorageUsedByOwner(ws.getOwnerId()))
                .build();
    }

    public void requireAiAccessAndConsumeQuota(UUID workspaceId, String feature) {
        String plan = getEffectivePlanForWorkspace(workspaceId);
        if (PLAN_FREE.equals(plan)) {
            throw new PlanUpgradeRequiredException(
                    PLAN_PRO,
                    feature,
                    "Tính năng Trợ lý AI yêu cầu gói PRO hoặc ENTERPRISE (dựa trên gói của Chủ sở hữu Workspace)."
            );
        }
        if (PLAN_ENTERPRISE.equals(plan)) {
            return; // Unlimited & priority
        }

        // PRO plan: shared daily quota across AI features per workspace
        if (redisTemplate != null) {
            try {
                String key = aiQuotaKey(workspaceId);
                Long current = redisTemplate.opsForValue().increment(key);
                if (current != null && current == 1L) {
                    redisTemplate.expire(key, Duration.ofHours(48));
                }
                if (current != null && current > PRO_AI_DAILY_LIMIT) {
                    throw new PlanQuotaExceededException(
                            PLAN_PRO,
                            feature,
                            PRO_AI_DAILY_LIMIT,
                            PRO_AI_DAILY_LIMIT,
                            "Workspace đã sử dụng hết " + PRO_AI_DAILY_LIMIT + " lượt AI/ngày của gói PRO. " +
                                    "Vui lòng thử lại vào ngày mai hoặc nâng cấp lên ENTERPRISE để dùng không giới hạn."
                    );
                }
            } catch (PlanQuotaExceededException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Không thể kiểm tra giới hạn AI Redis cho workspace {}: {}", workspaceId, e.getMessage());
            }
        }
    }

    public void requireAiAccessForProjectAndConsumeQuota(UUID projectId, String feature) {
        requireAiAccessAndConsumeQuota(resolveWorkspaceIdFromProject(projectId), feature);
    }

    public void requireAiAccessForTaskAndConsumeQuota(UUID taskId, String feature) {
        requireAiAccessAndConsumeQuota(resolveWorkspaceIdFromTask(taskId), feature);
    }

    public void requireCustomRbacAccess(UUID workspaceId) {
        String plan = getEffectivePlanForWorkspace(workspaceId);
        if (!PLAN_ENTERPRISE.equals(plan)) {
            throw new PlanUpgradeRequiredException(
                    PLAN_ENTERPRISE,
                    "CUSTOM_RBAC",
                    "Tính năng Phân quyền RBAC tùy chỉnh (Custom Roles & Overrides) yêu cầu gói ENTERPRISE. " +
                            "Các gói FREE và PRO vẫn sử dụng đầy đủ 3 vai trò mặc định: ADMIN, MEMBER, VIEWER."
            );
        }
    }

    public void requireStorageQuotaForWorkspace(UUID workspaceId, long additionalBytes) {
        if (additionalBytes <= 0) return;
        WorkspaceEntity ws = getWorkspaceOrThrow(workspaceId);
        String plan = getEffectivePlanForUser(ws.getOwnerId());
        long limit = getStorageLimitBytes(plan);
        long used = calculateStorageUsedByOwner(ws.getOwnerId());

        if (used + additionalBytes > limit) {
            String requiredPlan = PLAN_FREE.equals(plan) ? PLAN_PRO : PLAN_ENTERPRISE;
            String limitLabel = formatBytes(limit);
            String usedLabel = formatBytes(used);
            throw new PlanUpgradeRequiredException(
                    requiredPlan,
                    "STORAGE_QUOTA",
                    "Dung lượng lưu trữ MinIO S3 đã vượt ngưỡng gói " + plan + " (" + usedLabel + " / " + limitLabel + "). " +
                            "Vui lòng xóa bớt tệp cũ hoặc nâng cấp gói để có thêm dung lượng."
            );
        }
    }

    public void requireStorageQuotaForProject(UUID projectId, long additionalBytes) {
        requireStorageQuotaForWorkspace(resolveWorkspaceIdFromProject(projectId), additionalBytes);
    }

    public void requireStorageQuotaForTask(UUID taskId, long additionalBytes) {
        requireStorageQuotaForWorkspace(resolveWorkspaceIdFromTask(taskId), additionalBytes);
    }

    private String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
