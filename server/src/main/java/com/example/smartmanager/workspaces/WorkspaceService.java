package com.example.smartmanager.workspaces;

import com.example.smartmanager.chat.ChatMessageRepository;
import com.example.smartmanager.email.EmailJob;
import com.example.smartmanager.email.EmailWorker;
import com.example.smartmanager.notifications.InvitationRepository;
import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectFileEntity;
import com.example.smartmanager.projects.ProjectFileRepository;
import com.example.smartmanager.projects.ProjectMemberEntity;
import com.example.smartmanager.projects.ProjectMemberId;
import com.example.smartmanager.projects.ProjectMemberRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskFileEntity;
import com.example.smartmanager.tasks.TaskFileRepository;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;

@Service
@Slf4j
public class WorkspaceService {

    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "MEMBER", "VIEWER");

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final RedisTemplate<String, Object> redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final WorkspaceFolderRepository workspaceFolderRepository;
    private final WorkspaceFileRepository workspaceFileRepository;
    private final ProjectFileRepository projectFileRepository;
    private final TaskFileRepository taskFileRepository;
    private final TaskRepository taskRepository;

    @Autowired(required = false)
    private com.example.smartmanager.minio.MinioService minioService;

    @Autowired(required = false)
    private WorkspaceMemberPermissionRepository workspaceMemberPermissionRepository;

    @Autowired(required = false)
    private ChatMessageRepository chatMessageRepository;

    @Autowired(required = false)
    private InvitationRepository invitationRepository;

    @Autowired(required = false)
    private com.example.smartmanager.plans.PlanEntitlementService planEntitlementService;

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

    private void scheduleMinioCleanup(List<String> urls) {
        if (minioService == null || urls == null || urls.isEmpty()) return;
        List<String> copy = new ArrayList<>(urls);
        runAfterCommit(() -> copy.forEach(minioService::deleteObjectByUrl));
    }

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            @Qualifier("redisTemplate") RedisTemplate<String, Object> redisTemplate,
            SimpMessagingTemplate messagingTemplate,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            WorkspaceFolderRepository workspaceFolderRepository,
            WorkspaceFileRepository workspaceFileRepository,
            ProjectFileRepository projectFileRepository,
            TaskFileRepository taskFileRepository,
            TaskRepository taskRepository) {
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.redisTemplate = redisTemplate;
        this.messagingTemplate = messagingTemplate;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.workspaceFolderRepository = workspaceFolderRepository;
        this.workspaceFileRepository = workspaceFileRepository;
        this.projectFileRepository = projectFileRepository;
        this.taskFileRepository = taskFileRepository;
        this.taskRepository = taskRepository;
    }

    public static final int FREE_PLAN_MAX_WORKSPACES = 3;

    @Transactional
    public WorkspaceEntity createWorkspace(WorkspaceEntity workspace, String ownerId) {
        // Prevent JPA entity mass-assignment (id injection / cross-tenant workspace takeover)
        workspace.setId(null);
        if (workspace.getName() == null || workspace.getName().isBlank()) {
            throw new IllegalArgumentException("Tên không gian làm việc không được để trống");
        }
        workspace.setName(workspace.getName().trim());

        UUID ownerUuid = UUID.fromString(ownerId);
        userRepository.findById(ownerUuid).ifPresent(owner -> {
            String plan = owner.getSubscriptionPlan() != null ? owner.getSubscriptionPlan() : "FREE";
            boolean isSystemAdmin = "ADMIN".equalsIgnoreCase(owner.getSystemRole());
            if (!isSystemAdmin && "FREE".equalsIgnoreCase(plan)) {
                long ownedCount = workspaceRepository.countByOwnerId(ownerUuid);
                if (ownedCount >= FREE_PLAN_MAX_WORKSPACES) {
                    throw new IllegalArgumentException(
                            "Gói Miễn Phí (FREE) giới hạn tối đa " + FREE_PLAN_MAX_WORKSPACES +
                            " Workspace sở hữu. Vui lòng nâng cấp lên gói PRO hoặc ENTERPRISE để tạo không giới hạn."
                    );
                }
            }
        });

        workspace.setOwnerId(ownerUuid);
        WorkspaceEntity savedWorkspace = workspaceRepository.save(workspace);

        WorkspaceMemberId memberId = new WorkspaceMemberId(savedWorkspace.getId(), ownerUuid);
        WorkspaceMemberEntity member = new WorkspaceMemberEntity(memberId, "ADMIN", LocalDateTime.now());
        workspaceMemberRepository.save(member);

        return savedWorkspace;
    }

    @Transactional
    public void addMember(String workspaceId, String email, String role) {
        String normalizedRole = role != null && !role.isBlank() ? role.trim().toUpperCase(Locale.ROOT) : "MEMBER";
        if (!VALID_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, MEMBER hoặc VIEWER.");
        }

        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .or(() -> userRepository.findByEmail(email))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thành viên với email này"));

        UUID wsId = UUID.fromString(workspaceId);
        WorkspaceMemberId memberId = new WorkspaceMemberId(wsId, user.getId());
        if (workspaceMemberRepository.existsById(memberId)) {
            throw new IllegalArgumentException("Thành viên đã ở trong không gian làm việc này rồi");
        }

        WorkspaceMemberEntity member = new WorkspaceMemberEntity(memberId, normalizedRole, LocalDateTime.now());
        workspaceMemberRepository.save(member);

        WorkspaceEntity ws = workspaceRepository.findById(wsId).orElse(null);
        String wsName = ws != null ? ws.getName() : "Workspace";

        List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(wsId);
        for (ProjectEntity p : allProjects) {
            ProjectMemberId pmId = new ProjectMemberId(p.getId(), user.getId());
            if (!projectMemberRepository.existsById(pmId)) {
                projectMemberRepository.save(new ProjectMemberEntity(pmId, normalizedRole, LocalDateTime.now()));
            }
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("userId", user.getId().toString());
        payload.put("email", user.getEmail());
        payload.put("fullname", user.getFullname());
        payload.put("avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "");
        payload.put("role", normalizedRole);

        List<String> projectIds = allProjects.stream().map(p -> p.getId().toString()).toList();
        EmailJob job = new EmailJob(
                user.getEmail(),
                workspaceId,
                wsName,
                normalizedRole,
                "Admin",
                "Lời mời tham gia không gian làm việc " + wsName,
                "Bạn vừa được mời tham gia không gian làm việc " + wsName + " với vai trò " + normalizedRole
        );

        notificationService.createNotification(
                user.getId().toString(),
                "Bạn được mời vào Workspace mới",
                "Bạn đã được thêm vào không gian làm việc \"" + wsName + "\" với vai trò: " + normalizedRole,
                "WORKSPACE"
        );

        runAfterCommit(() -> {
            try {
                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "ADD_MEMBER");
                socketMsg.put("workspaceId", workspaceId);
                socketMsg.put("payload", payload);
                messagingTemplate.convertAndSend("/topic/workspaces/" + workspaceId, socketMsg);

                for (String pId : projectIds) {
                    Map<String, Object> pSocketMsg = new HashMap<>();
                    pSocketMsg.put("action", "ADD_MEMBER");
                    pSocketMsg.put("projectId", pId);
                    pSocketMsg.put("payload", payload);
                    messagingTemplate.convertAndSend("/topic/projects/" + pId, pSocketMsg);
                }
            } catch (Exception e) {
                log.warn("Failed to broadcast ADD_MEMBER: {}", e.getMessage());
            }
            try {
                redisTemplate.opsForList().leftPush(EmailWorker.QUEUE_NAME, job);
            } catch (Exception e) {
                log.warn("Failed to enqueue invitation email job to Redis: {}", e.getMessage());
            }
        });
    }

    public List<WorkspaceEntity> getUserWorkspaces(String userId) {
        List<WorkspaceMemberEntity> memberships = workspaceMemberRepository.findByIdUserId(UUID.fromString(userId));
        List<UUID> workspaceIds = memberships.stream().map(m -> m.getId().getWorkspaceId()).toList();
        return workspaceRepository.findAllById(workspaceIds);
    }

    public List<WorkspaceMemberDto> getWorkspaceMembers(String workspaceId) {
        return workspaceMemberRepository.findMembersWithDetails(UUID.fromString(workspaceId));
    }

    @Transactional
    public void removeMember(String workspaceId, String userId) {
        UUID wsUuid = UUID.fromString(workspaceId);
        UUID userUuid = UUID.fromString(userId);
        WorkspaceEntity ws = workspaceRepository.findById(wsUuid)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy không gian làm việc"));
        if (ws.getOwnerId() != null && ws.getOwnerId().equals(userUuid)) {
            throw new IllegalArgumentException("Không thể xóa Chủ sở hữu (Owner) khỏi không gian làm việc");
        }
        WorkspaceMemberId memberId = new WorkspaceMemberId(wsUuid, userUuid);
        if (!workspaceMemberRepository.existsById(memberId)) {
            throw new IllegalArgumentException("Thành viên không tồn tại trong không gian làm việc này");
        }
        workspaceMemberRepository.deleteById(memberId);

        // Clean up orphaned permission overrides so removed member never retains access
        if (workspaceMemberPermissionRepository != null) {
            workspaceMemberPermissionRepository.deleteByIdWorkspaceIdAndIdUserId(wsUuid, userUuid);
        }

        List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(wsUuid);
        for (ProjectEntity p : allProjects) {
            ProjectMemberId pmId = new ProjectMemberId(p.getId(), userUuid);
            if (projectMemberRepository.existsById(pmId)) {
                projectMemberRepository.deleteById(pmId);
            }
        }

        List<String> projectIds = allProjects.stream().map(p -> p.getId().toString()).toList();
        runAfterCommit(() -> {
            try {
                Map<String, Object> payload = Map.of("userId", userId);
                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "REMOVE_MEMBER");
                socketMsg.put("workspaceId", workspaceId);
                socketMsg.put("payload", payload);
                messagingTemplate.convertAndSend("/topic/workspaces/" + workspaceId, socketMsg);

                for (String pId : projectIds) {
                    Map<String, Object> pSocketMsg = new HashMap<>();
                    pSocketMsg.put("action", "REMOVE_MEMBER");
                    pSocketMsg.put("projectId", pId);
                    pSocketMsg.put("payload", payload);
                    messagingTemplate.convertAndSend("/topic/projects/" + pId, pSocketMsg);
                }
            } catch (Exception e) {
                log.warn("Failed to broadcast REMOVE_MEMBER: {}", e.getMessage());
            }
        });
    }

    @Transactional
    public void updateMemberRole(String workspaceId, String userId, String newRole) {
        String normalizedRole = newRole != null ? newRole.trim().toUpperCase(Locale.ROOT) : "";
        if (!VALID_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, MEMBER hoặc VIEWER.");
        }

        UUID wsUuid = UUID.fromString(workspaceId);
        UUID userUuid = UUID.fromString(userId);
        WorkspaceEntity ws = workspaceRepository.findById(wsUuid)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy không gian làm việc"));
        if (ws.getOwnerId() != null && ws.getOwnerId().equals(userUuid) && !"ADMIN".equals(normalizedRole)) {
            throw new IllegalArgumentException("Không thể hạ quyền của Chủ sở hữu (Owner) không gian làm việc");
        }
        WorkspaceMemberId memberId = new WorkspaceMemberId(wsUuid, userUuid);
        WorkspaceMemberEntity member = workspaceMemberRepository.findById(memberId)
                .orElseThrow(() -> new IllegalArgumentException("Thành viên không tồn tại trong không gian làm việc này"));
        member.setRole(normalizedRole);
        member.setRoleId(null);
        workspaceMemberRepository.save(member);

        List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(wsUuid);
        for (ProjectEntity p : allProjects) {
            ProjectMemberId pmId = new ProjectMemberId(p.getId(), userUuid);
            projectMemberRepository.findById(pmId).ifPresent(pm -> {
                pm.setRole(normalizedRole);
                projectMemberRepository.save(pm);
            });
        }

        List<String> projectIds = allProjects.stream().map(p -> p.getId().toString()).toList();
        runAfterCommit(() -> {
            try {
                Map<String, Object> payload = new HashMap<>();
                payload.put("userId", userId);
                payload.put("role", normalizedRole);
                payload.put("roleId", null);
                payload.put("customRoleName", null);

                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "UPDATE_MEMBER");
                socketMsg.put("workspaceId", workspaceId);
                socketMsg.put("payload", payload);
                messagingTemplate.convertAndSend("/topic/workspaces/" + workspaceId, socketMsg);

                for (String pId : projectIds) {
                    Map<String, Object> pSocketMsg = new HashMap<>();
                    pSocketMsg.put("action", "UPDATE_MEMBER");
                    pSocketMsg.put("projectId", pId);
                    pSocketMsg.put("payload", payload);
                    messagingTemplate.convertAndSend("/topic/projects/" + pId, pSocketMsg);
                }
            } catch (Exception e) {
                log.warn("Failed to broadcast UPDATE_MEMBER: {}", e.getMessage());
            }
        });
    }

    public List<WorkspaceFolderEntity> getWorkspaceFolders(String workspaceId, String parentId) {
        UUID wsId = UUID.fromString(workspaceId);
        if (parentId == null || parentId.trim().isEmpty() || "null".equalsIgnoreCase(parentId)) {
            return workspaceFolderRepository.findByWorkspaceIdAndParentIdIsNull(wsId);
        } else {
            return workspaceFolderRepository.findByWorkspaceIdAndParentId(wsId, UUID.fromString(parentId));
        }
    }

    public List<WorkspaceFileEntity> getWorkspaceFiles(String workspaceId, String folderId) {
        UUID wsId = UUID.fromString(workspaceId);
        List<WorkspaceFileEntity> files;
        if (folderId == null || folderId.trim().isEmpty() || "null".equalsIgnoreCase(folderId)) {
            files = workspaceFileRepository.findByWorkspaceIdAndFolderIdIsNull(wsId);
        } else {
            files = workspaceFileRepository.findByWorkspaceIdAndFolderId(wsId, UUID.fromString(folderId));
        }
        for (WorkspaceFileEntity f : files) {
            f.setUrl(refreshUrl(f.getUrl()));
        }
        return files;
    }

    @Transactional
    public WorkspaceFolderEntity createWorkspaceFolder(String workspaceId, String name, String parentId, String creatorId) {
        UUID wsId = UUID.fromString(workspaceId);
        WorkspaceFolderEntity folder = new WorkspaceFolderEntity();
        folder.setWorkspaceId(wsId);
        folder.setName(name.trim());
        if (parentId != null && !parentId.trim().isEmpty() && !"null".equalsIgnoreCase(parentId)) {
            UUID parentUuid = UUID.fromString(parentId);
            WorkspaceFolderEntity parent = workspaceFolderRepository.findById(parentUuid)
                    .orElseThrow(() -> new IllegalArgumentException("Thư mục cha không tồn tại"));
            if (!wsId.equals(parent.getWorkspaceId())) {
                throw new IllegalArgumentException("Thư mục cha không thuộc Workspace này");
            }
            folder.setParentId(parentUuid);
        }
        if (creatorId != null && !creatorId.trim().isEmpty() && !"null".equalsIgnoreCase(creatorId)) {
            folder.setCreatedBy(UUID.fromString(creatorId));
        }
        folder.setCreatedAt(LocalDateTime.now());
        return workspaceFolderRepository.save(folder);
    }

    @Transactional
    public void deleteWorkspaceFolder(String workspaceId, String folderId) {
        UUID fId = UUID.fromString(folderId);
        WorkspaceFolderEntity folder = workspaceFolderRepository.findById(fId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thư mục"));
        if (!folder.getWorkspaceId().toString().equals(workspaceId)) {
            throw new IllegalArgumentException("Thư mục không thuộc Workspace này");
        }
        List<String> urlsToDelete = new ArrayList<>();
        deleteWorkspaceFolderRecursive(fId, urlsToDelete);
        scheduleMinioCleanup(urlsToDelete);
    }

    @Transactional
    public void deleteWorkspaceFolder(String folderId) {
        List<String> urlsToDelete = new ArrayList<>();
        deleteWorkspaceFolderRecursive(UUID.fromString(folderId), urlsToDelete);
        scheduleMinioCleanup(urlsToDelete);
    }

    private void deleteWorkspaceFolderRecursive(UUID folderId, List<String> urlsToDelete) {
        Optional<WorkspaceFolderEntity> folderOpt = workspaceFolderRepository.findById(folderId);
        if (folderOpt.isEmpty()) return;
        UUID workspaceId = folderOpt.get().getWorkspaceId();

        List<WorkspaceFolderEntity> subfolders = workspaceFolderRepository.findByWorkspaceIdAndParentId(workspaceId, folderId);
        for (WorkspaceFolderEntity sub : subfolders) {
            deleteWorkspaceFolderRecursive(sub.getId(), urlsToDelete);
        }

        List<WorkspaceFileEntity> files = workspaceFileRepository.findByFolderId(folderId);
        files.forEach(f -> urlsToDelete.add(f.getUrl()));
        workspaceFileRepository.deleteAll(files);

        workspaceFolderRepository.deleteById(folderId);
    }

    @Transactional
    public WorkspaceFileEntity saveWorkspaceFile(String workspaceId, WorkspaceFileEntity file, String uploaderId) {
        UUID wsId = UUID.fromString(workspaceId);
        if (planEntitlementService != null) {
            planEntitlementService.requireStorageQuotaForWorkspace(wsId, Math.max(0L, file.getSize()));
        }
        // Prevent mass-assignment id hijacking
        file.setId(null);
        file.setWorkspaceId(wsId);
        if (file.getFolderId() != null) {
            WorkspaceFolderEntity folder = workspaceFolderRepository.findById(file.getFolderId())
                    .orElseThrow(() -> new IllegalArgumentException("Thư mục đích không tồn tại"));
            if (!wsId.equals(folder.getWorkspaceId())) {
                throw new IllegalArgumentException("Thư mục đích không thuộc Workspace này");
            }
        }
        if (uploaderId != null) {
            file.setUploaderId(UUID.fromString(uploaderId));
        }
        file.setUploadedAt(LocalDateTime.now());
        return workspaceFileRepository.save(file);
    }

    @Transactional
    public void deleteWorkspaceFile(String workspaceId, String fileId) {
        UUID fId = UUID.fromString(fileId);
        WorkspaceFileEntity file = workspaceFileRepository.findById(fId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tệp tin"));
        if (!file.getWorkspaceId().toString().equals(workspaceId)) {
            throw new IllegalArgumentException("Tệp tin không thuộc Workspace này");
        }
        String url = file.getUrl();
        workspaceFileRepository.deleteById(fId);
        scheduleMinioCleanup(List.of(url));
    }

    @Transactional
    public void deleteWorkspaceFile(String fileId) {
        UUID fId = UUID.fromString(fileId);
        workspaceFileRepository.findById(fId).ifPresent(f -> {
            String url = f.getUrl();
            workspaceFileRepository.deleteById(fId);
            scheduleMinioCleanup(List.of(url));
        });
    }

    public List<AccessibleDocumentDto> getAllAccessibleDocuments(String workspaceId, String userId) {
        UUID wsId = UUID.fromString(workspaceId);
        UUID uId = UUID.fromString(userId);

        List<AccessibleDocumentDto> documents = new ArrayList<>();

        WorkspaceMemberEntity member = workspaceMemberRepository.findById(new WorkspaceMemberId(wsId, uId)).orElse(null);
        if (member == null) {
            return documents;
        }
        boolean isWorkspaceAdmin = "ADMIN".equalsIgnoreCase(member.getRole());

        List<WorkspaceFileEntity> wsFiles = workspaceFileRepository.findByWorkspaceId(wsId);
        for (WorkspaceFileEntity file : wsFiles) {
            documents.add(new AccessibleDocumentDto(
                    file.getId().toString(),
                    file.getName(),
                    refreshUrl(file.getUrl()),
                    file.getSize(),
                    file.getType(),
                    file.getUploadedAt(),
                    "Workspace",
                    null
            ));
        }

        List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(wsId);
        Map<UUID, ProjectEntity> accessibleProjectsById = new HashMap<>();
        for (ProjectEntity project : allProjects) {
            boolean hasProjectAccess = isWorkspaceAdmin
                    || projectMemberRepository.findById(new ProjectMemberId(project.getId(), uId)).isPresent();
            if (hasProjectAccess) {
                accessibleProjectsById.put(project.getId(), project);
            }
        }

        if (!accessibleProjectsById.isEmpty()) {
            List<ProjectFileEntity> allProjectFiles = projectFileRepository.findByProjectIdInOrderByUploadedAtDesc(accessibleProjectsById.keySet());
            for (ProjectFileEntity file : allProjectFiles) {
                ProjectEntity project = accessibleProjectsById.get(file.getProjectId());
                if (project != null) {
                    documents.add(new AccessibleDocumentDto(
                            file.getId().toString(),
                            file.getName(),
                            refreshUrl(file.getUrl()),
                            file.getSize(),
                            file.getType(),
                            file.getUploadedAt(),
                            "Dự án: " + project.getName(),
                            project.getId().toString()
                    ));
                }
            }

            Map<UUID, TaskEntity> tasksById = new HashMap<>();
            for (UUID pId : accessibleProjectsById.keySet()) {
                for (TaskEntity task : taskRepository.findByProjectId(pId)) {
                    tasksById.put(task.getId(), task);
                }
            }

            if (!tasksById.isEmpty()) {
                List<TaskFileEntity> allTaskFiles = taskFileRepository.findByTaskIdInOrderByUploadedAtDesc(tasksById.keySet());
                for (TaskFileEntity file : allTaskFiles) {
                    TaskEntity task = tasksById.get(file.getTaskId());
                    if (task != null) {
                        ProjectEntity project = accessibleProjectsById.get(task.getProjectId());
                        String projName = project != null ? project.getName() : "";
                        documents.add(new AccessibleDocumentDto(
                                file.getId().toString(),
                                file.getName(),
                                refreshUrl(file.getUrl()),
                                file.getSize(),
                                file.getType(),
                                file.getUploadedAt(),
                                "Công việc (" + task.getTitle() + ") trong dự án \"" + projName + "\"",
                                task.getProjectId() != null ? task.getProjectId().toString() : null
                        ));
                    }
                }
            }
        }

        documents.sort((d1, d2) -> d2.getUploadedAt().compareTo(d1.getUploadedAt()));
        return documents;
    }

    @Transactional
    public void deleteWorkspace(String workspaceId) {
        UUID wsId = UUID.fromString(workspaceId);
        List<String> urlsToDelete = new ArrayList<>();

        workspaceFileRepository.findByWorkspaceId(wsId).forEach(f -> urlsToDelete.add(f.getUrl()));

        List<ProjectEntity> projects = projectRepository.findByWorkspaceId(wsId);
        for (ProjectEntity project : projects) {
            UUID projId = project.getId();
            projectFileRepository.findByProjectIdOrderByUploadedAtDesc(projId).forEach(f -> urlsToDelete.add(f.getUrl()));
            List<UUID> taskIds = taskRepository.findByProjectId(projId).stream().map(TaskEntity::getId).toList();
            if (!taskIds.isEmpty()) {
                taskFileRepository.findByTaskIdInOrderByUploadedAtDesc(taskIds).forEach(tf -> urlsToDelete.add(tf.getUrl()));
            }
            if (chatMessageRepository != null) {
                chatMessageRepository.deleteByTargetTypeAndTargetId("PROJECT", projId);
            }
            if (invitationRepository != null) {
                invitationRepository.deleteByTargetTypeAndTargetId("PROJECT", projId);
            }
            projectRepository.delete(project);
        }

        if (chatMessageRepository != null) {
            chatMessageRepository.deleteByTargetTypeAndTargetId("WORKSPACE", wsId);
        }
        if (invitationRepository != null) {
            invitationRepository.deleteByTargetTypeAndTargetId("WORKSPACE", wsId);
        }

        workspaceMemberRepository.deleteAll(workspaceMemberRepository.findByIdWorkspaceId(wsId));
        workspaceFileRepository.deleteByWorkspaceId(wsId);
        // Use single bulk DELETE query to avoid StaleStateException with nested folder ON DELETE CASCADE
        workspaceFolderRepository.deleteAllByWorkspaceIdBulk(wsId);
        workspaceRepository.deleteById(wsId);

        scheduleMinioCleanup(urlsToDelete);
    }
}
