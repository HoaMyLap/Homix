package com.example.smartmanager.tasks;

import com.example.smartmanager.ai.OpenRouterServiceClient;
import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectMemberId;
import com.example.smartmanager.projects.ProjectMemberRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.workspaces.WorkspaceMemberId;
import com.example.smartmanager.workspaces.WorkspaceMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class TaskService {

    private static final Set<String> VALID_STATUSES = Set.of("TODO", "IN_PROGRESS", "DONE");
    private static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "URGENT");

    private final TaskRepository taskRepository;
    private final TaskLogRepository taskLogRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationService notificationService;
    private final OpenRouterServiceClient openRouterServiceClient;
    private final TaskFileRepository taskFileRepository;

    @Autowired(required = false)
    private com.example.smartmanager.minio.MinioService minioService;

    @Autowired(required = false)
    private com.example.smartmanager.plans.PlanEntitlementService planEntitlementService;

    @Autowired(required = false)
    private ProjectRepository projectRepository;

    @Autowired(required = false)
    private ProjectMemberRepository projectMemberRepository;

    @Autowired(required = false)
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Autowired(required = false)
    private com.example.smartmanager.ai.AiReportService aiReportService;

    private String refreshUrl(String url) {
        return minioService != null ? minioService.refreshPresignedUrlIfNeeded(url) : url;
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void broadcastProjectMessage(String projectId, TaskMessage message) {
        runAfterCommit(() -> {
            if (aiReportService != null) {
                aiReportService.markProjectReportStale(projectId);
            }
            try {
                messagingTemplate.convertAndSend("/topic/projects/" + projectId, message);
            } catch (Exception e) {
                log.warn("Failed to broadcast task websocket message: {}", e.getMessage());
            }
        });
    }

    private void validateAssigneeMembership(UUID projectId, UUID assigneeId) {
        if (assigneeId == null || projectId == null) return;
        if (projectMemberRepository == null || projectRepository == null || workspaceMemberRepository == null) return;
        boolean isProjectMember = projectMemberRepository.existsById(new ProjectMemberId(projectId, assigneeId));
        if (isProjectMember) return;
        Optional<ProjectEntity> projOpt = projectRepository.findById(projectId);
        if (projOpt.isPresent()) {
            boolean isWsMember = workspaceMemberRepository.existsById(new WorkspaceMemberId(projOpt.get().getWorkspaceId(), assigneeId));
            if (isWsMember) return;
        }
        throw new IllegalArgumentException("Người được phân công không phải là thành viên của dự án hoặc không gian làm việc này.");
    }

    private String validateAndNormalizeStatus(String status) {
        String s = (status == null || status.isBlank()) ? "TODO" : status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(s)) {
            throw new IllegalArgumentException("Trạng thái công việc không hợp lệ (Chỉ chấp nhận TODO, IN_PROGRESS, DONE).");
        }
        return s;
    }

    private String validateAndNormalizePriority(String priority) {
        String p = (priority == null || priority.isBlank()) ? "MEDIUM" : priority.trim().toUpperCase(Locale.ROOT);
        if (!VALID_PRIORITIES.contains(p)) {
            throw new IllegalArgumentException("Mức độ ưu tiên không hợp lệ (Chỉ chấp nhận LOW, MEDIUM, HIGH, URGENT).");
        }
        return p;
    }

    @Transactional
    public TaskEntity createTask(TaskEntity task, String creatorId) {
        // Prevent JPA entity mass-assignment (id injection)
        task.setId(null);
        if (task.getTitle() == null || task.getTitle().isBlank()) {
            throw new IllegalArgumentException("Tiêu đề công việc không được để trống");
        }
        task.setTitle(task.getTitle().trim());
        task.setStatus(validateAndNormalizeStatus(task.getStatus()));
        task.setPriority(validateAndNormalizePriority(task.getPriority()));

        if (task.getParentTaskId() != null) {
            TaskEntity parent = taskRepository.findById(task.getParentTaskId())
                    .orElseThrow(() -> new IllegalArgumentException("Công việc cha không tồn tại"));
            if (!parent.getProjectId().equals(task.getProjectId())) {
                throw new IllegalArgumentException("Công việc cha không thuộc cùng dự án");
            }
        }
        validateAssigneeMembership(task.getProjectId(), task.getAssigneeId());

        if (creatorId != null) {
            task.setCreatorId(UUID.fromString(creatorId));
        }

        // Tính toán position tách biệt cho root tasks và subtasks
        Optional<TaskEntity> lastTaskOpt;
        if (task.getParentTaskId() != null) {
            lastTaskOpt = taskRepository.findFirstByParentTaskIdOrderByPositionDesc(task.getParentTaskId());
        } else {
            lastTaskOpt = taskRepository.findFirstByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionDesc(
                    task.getProjectId(), task.getStatus());
            if (lastTaskOpt.isEmpty()) {
                lastTaskOpt = taskRepository.findFirstByProjectIdAndStatusOrderByPositionDesc(
                        task.getProjectId(), task.getStatus());
            }
        }
        task.setPosition(lastTaskOpt.map(t -> t.getPosition() + 1.0).orElse(1.0));

        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        TaskEntity saved = taskRepository.save(task);

        TaskLogEntity logEntry = new TaskLogEntity(
                null,
                saved.getId(),
                creatorId != null ? UUID.fromString(creatorId) : null,
                "CREATE",
                null,
                "Đã tạo công việc: " + saved.getTitle(),
                LocalDateTime.now()
        );
        taskLogRepository.save(logEntry);

        if (saved.getAssigneeId() != null && (creatorId == null || !creatorId.equals(saved.getAssigneeId().toString()))) {
            notificationService.createNotificationWithNav(
                    saved.getAssigneeId().toString(),
                    "Bạn được giao công việc mới",
                    "Bạn đã được giao công việc: \"" + saved.getTitle() + "\"",
                    "ASSIGNMENT",
                    null,
                    saved.getProjectId(),
                    saved.getId(),
                    null
            );
        }

        broadcastProjectMessage(saved.getProjectId().toString(), new TaskMessage(
                "CREATE",
                saved.getId().toString(),
                saved.getProjectId().toString(),
                saved,
                creatorId
        ));

        return saved;
    }

    public List<TaskEntity> getProjectTasks(String projectId) {
        return taskRepository.findByProjectId(UUID.fromString(projectId));
    }

    public List<TaskEntity> getTasksByStatus(String projectId, String status) {
        return taskRepository.findByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionAsc(
                UUID.fromString(projectId), status);
    }

    public TaskEntity getTaskById(String taskId) {
        return taskRepository.findById(UUID.fromString(taskId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy công việc với ID: " + taskId));
    }

    public List<TaskEntity> getSubtasks(String taskId) {
        return taskRepository.findByParentTaskIdOrderByPositionAsc(UUID.fromString(taskId));
    }

    @Transactional
    public void deleteTask(String taskId, String userId) {
        TaskEntity task = getTaskById(taskId);
        List<String> urlsToDelete = new ArrayList<>();
        if (taskFileRepository != null) {
            taskFileRepository.findByTaskIdOrderByUploadedAtDesc(task.getId())
                    .forEach(f -> urlsToDelete.add(f.getUrl()));
        }

        // Do NOT insert a TaskLogEntity referencing the deleted task (ON DELETE CASCADE wipes it / violates FK)
        taskRepository.delete(task);

        if (minioService != null && !urlsToDelete.isEmpty()) {
            runAfterCommit(() -> urlsToDelete.forEach(minioService::deleteObjectByUrl));
        }

        broadcastProjectMessage(task.getProjectId().toString(), new TaskMessage(
                "DELETE",
                task.getId().toString(),
                task.getProjectId().toString(),
                task,
                userId
        ));
    }

    @Transactional
    public TaskEntity moveTask(String taskId, String newStatus, Double prevPosition, Double nextPosition, String userId) {
        TaskEntity task = getTaskById(taskId);
        String oldStatus = task.getStatus();
        String validatedStatus = validateAndNormalizeStatus(newStatus);

        if (prevPosition != null && nextPosition != null && prevPosition > nextPosition) {
            throw new IllegalArgumentException("Vị trí kéo thả không hợp lệ (prevPosition > nextPosition).");
        }

        double newPosition;
        boolean needsImmediateReindex = false;
        if (prevPosition == null && nextPosition == null) {
            newPosition = 1.0;
        } else if (prevPosition == null) {
            newPosition = nextPosition - 1.0;
        } else if (nextPosition == null) {
            newPosition = prevPosition + 1.0;
        } else {
            newPosition = (prevPosition + nextPosition) / 2.0;
            if (newPosition == prevPosition || newPosition == nextPosition || (nextPosition - prevPosition) < 1e-9) {
                needsImmediateReindex = true;
            }
        }

        task.setStatus(validatedStatus);
        if ("DONE".equals(oldStatus) && !"DONE".equals(validatedStatus)) {
            task.setReminded(false);
        }
        task.setPosition(newPosition);
        task.setUpdatedAt(LocalDateTime.now());
        TaskEntity saved = taskRepository.save(task);

        if (needsImmediateReindex && saved.getParentTaskId() == null) {
            List<TaskEntity> columnTasks = taskRepository.findByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionAsc(
                    saved.getProjectId(), validatedStatus);
            double pos = 1000.0;
            for (TaskEntity t : columnTasks) {
                t.setPosition(pos);
                taskRepository.save(t);
                if (t.getId().equals(saved.getId())) {
                    saved.setPosition(pos);
                }
                pos += 1000.0;
            }
        }

        if (!oldStatus.equals(validatedStatus)) {
            TaskLogEntity logEntry = new TaskLogEntity(
                    null,
                    saved.getId(),
                    userId != null ? UUID.fromString(userId) : null,
                    "UPDATE_STATUS",
                    oldStatus,
                    validatedStatus,
                    LocalDateTime.now()
            );
            taskLogRepository.save(logEntry);

            if (saved.getAssigneeId() != null && (userId == null || !userId.equals(saved.getAssigneeId().toString()))) {
                notificationService.createNotificationWithNav(
                        saved.getAssigneeId().toString(),
                        "Công việc của bạn đã thay đổi trạng thái",
                        "Công việc \"" + saved.getTitle() + "\" được chuyển sang cột: " + validatedStatus,
                        "ASSIGNMENT",
                        null,
                        saved.getProjectId(),
                        saved.getId(),
                        null
                );
            }
        }

        broadcastProjectMessage(saved.getProjectId().toString(), new TaskMessage(
                "MOVE",
                saved.getId().toString(),
                saved.getProjectId().toString(),
                saved,
                userId
        ));

        return saved;
    }

    @Transactional
    public TaskEntity updateTask(TaskEntity taskDetails, String userId) {
        TaskEntity task = getTaskById(taskDetails.getId().toString());

        // Enforce client optimistic locking when version is supplied
        if (taskDetails.getVersion() != null && task.getVersion() != null
                && !taskDetails.getVersion().equals(task.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(TaskEntity.class, task.getId());
        }

        if (taskDetails.getTitle() != null) {
            if (taskDetails.getTitle().isBlank()) {
                throw new IllegalArgumentException("Tiêu đề công việc không được để trống");
            }
            task.setTitle(taskDetails.getTitle().trim());
        }
        if (taskDetails.getDescription() != null) {
            task.setDescription(taskDetails.getDescription());
        }
        if (taskDetails.getPriority() != null) {
            task.setPriority(validateAndNormalizePriority(taskDetails.getPriority()));
        }

        validateAssigneeMembership(task.getProjectId(), taskDetails.getAssigneeId());

        UUID oldAssignee = task.getAssigneeId();
        if (taskDetails.getDueDate() != null && !taskDetails.getDueDate().equals(task.getDueDate())) {
            task.setReminded(false);
        } else if (taskDetails.getDueDate() == null && task.getDueDate() != null) {
            task.setReminded(false);
        }

        task.setDueDate(taskDetails.getDueDate());
        task.setAssigneeId(taskDetails.getAssigneeId());
        task.setUpdatedAt(LocalDateTime.now());

        TaskEntity saved = taskRepository.save(task);

        TaskLogEntity logEntry = new TaskLogEntity(
                null,
                saved.getId(),
                userId != null ? UUID.fromString(userId) : null,
                "UPDATE",
                null,
                "Đã cập nhật chi tiết công việc",
                LocalDateTime.now()
        );
        taskLogRepository.save(logEntry);

        if (saved.getAssigneeId() != null && !saved.getAssigneeId().equals(oldAssignee) &&
                (userId == null || !userId.equals(saved.getAssigneeId().toString()))) {
            notificationService.createNotificationWithNav(
                    saved.getAssigneeId().toString(),
                    "Bạn được phân công công việc mới",
                    "Bạn được phân công quản trị công việc: \"" + saved.getTitle() + "\"",
                    "ASSIGNMENT",
                    null,
                    saved.getProjectId(),
                    saved.getId(),
                    null
            );
        }

        broadcastProjectMessage(saved.getProjectId().toString(), new TaskMessage(
                "UPDATE",
                saved.getId().toString(),
                saved.getProjectId().toString(),
                saved,
                userId
        ));

        return saved;
    }

    public List<TaskLogEntity> getTaskLogs(String taskId) {
        return taskLogRepository.findByTaskIdOrderByCreatedAtDesc(UUID.fromString(taskId));
    }

    @Transactional
    public TaskEntity toggleTaskDone(String taskId, String userId) {
        TaskEntity task = getTaskById(taskId);
        String oldStatus = task.getStatus();
        String newStatus = "DONE".equals(oldStatus) ? "TODO" : "DONE";

        task.setStatus(newStatus);
        if ("DONE".equals(oldStatus) && !"DONE".equals(newStatus)) {
            task.setReminded(false);
        }
        task.setUpdatedAt(LocalDateTime.now());
        TaskEntity saved = taskRepository.save(task);

        TaskLogEntity logEntry = new TaskLogEntity(
                null,
                saved.getId(),
                userId != null ? UUID.fromString(userId) : null,
                "UPDATE_STATUS",
                oldStatus,
                newStatus,
                LocalDateTime.now()
        );
        taskLogRepository.save(logEntry);

        broadcastProjectMessage(saved.getProjectId().toString(), new TaskMessage(
                "UPDATE",
                saved.getId().toString(),
                saved.getProjectId().toString(),
                saved,
                userId
        ));

        return saved;
    }

    public List<String> suggestAiSubtasks(String taskId) {
        TaskEntity task = getTaskById(taskId);

        String prompt = String.format(
                "Bạn là một kiến trúc sư phần mềm chuyên nghiệp. Nhiệm vụ của bạn là đọc tiêu đề và mô tả công việc sau, " +
                "rồi phân tách nó thành các bước nhỏ hơn (sub-tasks) để lập trình viên thực hiện.\n" +
                "Tiêu đề: %s\n" +
                "Mô tả: %s\n\n" +
                "Hãy trả về kết quả dưới dạng mảng JSON chứa các chuỗi, ví dụ: [\"Chuẩn bị tài liệu\", \"Code logic endpoint\"]. " +
                "CHỈ TRẢ VỀ JSON array thô, không giải thích gì thêm, không bọc ngoài bằng bất kỳ thẻ text nào khác.",
                task.getTitle(),
                task.getDescription() != null ? task.getDescription() : "Không có mô tả."
        );

        String rawResponse = openRouterServiceClient.generateContent(prompt);
        return openRouterServiceClient.parseSubtasks(rawResponse);
    }

    @Transactional
    public List<TaskEntity> addBatchSubtasks(String taskId, List<String> subtaskTitles, String userId) {
        if (subtaskTitles == null || subtaskTitles.isEmpty()) {
            return List.of();
        }

        TaskEntity task = getTaskById(taskId);
        List<TaskEntity> createdSubtasks = new ArrayList<>();
        double currentPosition = taskRepository.findFirstByParentTaskIdOrderByPositionDesc(task.getId())
                .map(t -> t.getPosition() + 1.0)
                .orElse(1.0);

        for (String title : subtaskTitles) {
            if (title == null || title.trim().isEmpty()) continue;

            TaskEntity subtask = new TaskEntity();
            subtask.setTitle(title.trim());
            subtask.setStatus("TODO");
            subtask.setPriority("MEDIUM");
            subtask.setPosition(currentPosition++);
            subtask.setProjectId(task.getProjectId());
            subtask.setParentTaskId(task.getId());
            subtask.setCreatorId(userId != null ? UUID.fromString(userId) : null);
            subtask.setCreatedAt(LocalDateTime.now());
            subtask.setUpdatedAt(LocalDateTime.now());

            TaskEntity savedSub = taskRepository.save(subtask);
            createdSubtasks.add(savedSub);

            TaskLogEntity logEntry = new TaskLogEntity(
                    null,
                    savedSub.getId(),
                    userId != null ? UUID.fromString(userId) : null,
                    "CREATE",
                    null,
                    "Tạo subtask cho task \"" + task.getTitle() + "\": " + title.trim(),
                    LocalDateTime.now()
            );
            taskLogRepository.save(logEntry);

            broadcastProjectMessage(savedSub.getProjectId().toString(), new TaskMessage(
                    "CREATE",
                    savedSub.getId().toString(),
                    savedSub.getProjectId().toString(),
                    savedSub,
                    userId
            ));
        }

        return createdSubtasks;
    }

    // Do NOT annotate @Transactional here so DB connection is not held open during external OpenRouter HTTP call
    public List<TaskEntity> generateAiSubtasks(String taskId, String userId) {
        List<String> titles = suggestAiSubtasks(taskId);
        return addBatchSubtasks(taskId, titles, userId);
    }

    @Transactional
    public List<TaskEntity> createBatchTasks(BatchCreateTasksRequest request, String userId) {
        if (request.getTasks() == null || request.getTasks().isEmpty()) {
            throw new IllegalArgumentException("Danh sách công việc không được để trống");
        }
        UUID projectUuid = UUID.fromString(request.getProjectId());
        List<TaskEntity> createdList = new ArrayList<>();

        for (TaskEntity task : request.getTasks()) {
            if (task.getTitle() != null && !task.getTitle().isBlank()) {
                task.setId(null);
                task.setProjectId(projectUuid);
                if (task.getStatus() == null || task.getStatus().isBlank()) {
                    task.setStatus("TODO");
                }
                if (task.getPriority() == null || task.getPriority().isBlank()) {
                    task.setPriority("MEDIUM");
                }
                TaskEntity created = createTask(task, userId);
                createdList.add(created);
            }
        }
        return createdList;
    }

    public List<TaskFileEntity> getTaskFiles(String taskId) {
        List<TaskFileEntity> files = taskFileRepository.findByTaskIdOrderByUploadedAtDesc(UUID.fromString(taskId));
        for (TaskFileEntity f : files) {
            f.setUrl(refreshUrl(f.getUrl()));
        }
        return files;
    }

    @Transactional
    public TaskFileEntity saveTaskFile(String taskId, TaskFileEntity file, String uploaderId) {
        UUID tId = UUID.fromString(taskId);
        if (planEntitlementService != null) {
            planEntitlementService.requireStorageQuotaForTask(tId, Math.max(0L, file.getSize()));
        }
        file.setId(null);
        file.setTaskId(tId);
        if (uploaderId != null) {
            file.setUploaderId(UUID.fromString(uploaderId));
        }
        file.setUploadedAt(LocalDateTime.now());
        return taskFileRepository.save(file);
    }

    @Transactional
    public void deleteTaskFile(String taskId, String fileId) {
        UUID fId = UUID.fromString(fileId);
        TaskFileEntity file = taskFileRepository.findById(fId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tệp tin"));
        if (!file.getTaskId().toString().equals(taskId)) {
            throw new IllegalArgumentException("Tệp tin không thuộc công việc này");
        }
        String url = file.getUrl();
        taskFileRepository.deleteById(fId);
        if (minioService != null) {
            runAfterCommit(() -> minioService.deleteObjectByUrl(url));
        }
    }

    @Transactional
    public void deleteTaskFile(String fileId) {
        UUID fId = UUID.fromString(fileId);
        taskFileRepository.findById(fId).ifPresent(f -> {
            String url = f.getUrl();
            taskFileRepository.deleteById(fId);
            if (minioService != null) {
                runAfterCommit(() -> minioService.deleteObjectByUrl(url));
            }
        });
    }
}
