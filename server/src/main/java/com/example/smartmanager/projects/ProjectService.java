package com.example.smartmanager.projects;

import com.example.smartmanager.chat.ChatMessageRepository;
import com.example.smartmanager.notifications.InvitationRepository;
import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskFileEntity;
import com.example.smartmanager.tasks.TaskFileRepository;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceEntity;
import com.example.smartmanager.workspaces.WorkspaceMemberDto;
import com.example.smartmanager.workspaces.WorkspaceMemberEntity;
import com.example.smartmanager.workspaces.WorkspaceMemberId;
import com.example.smartmanager.workspaces.WorkspaceMemberRepository;
import com.example.smartmanager.workspaces.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProjectService {

    private static final Set<String> ALLOWED_USER_PROJECT_STATUSES = Set.of("ACTIVE", "ARCHIVED", "COMPLETED");

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final ProjectDeletionRequestRepository projectDeletionRequestRepository;
    private final ProjectFolderRepository projectFolderRepository;
    private final ProjectFileRepository projectFileRepository;

    @Autowired(required = false)
    private WorkspaceRepository workspaceRepository;

    @Autowired(required = false)
    private ChatMessageRepository chatMessageRepository;

    @Autowired(required = false)
    private InvitationRepository invitationRepository;

    @Autowired(required = false)
    private TaskRepository taskRepository;

    @Autowired(required = false)
    private TaskFileRepository taskFileRepository;

    @Autowired(required = false)
    private com.example.smartmanager.minio.MinioService minioService;

    @Autowired(required = false)
    private com.example.smartmanager.plans.PlanEntitlementService planEntitlementService;

    public static final int FREE_PLAN_MAX_PROJECTS_PER_WORKSPACE = 5;

    private String refreshUrl(String url) {
        return minioService != null ? minioService.refreshPresignedUrlIfNeeded(url) : url;
    }

    private void scheduleMinioCleanup(List<String> urls) {
        if (minioService == null || urls == null || urls.isEmpty()) return;
        List<String> copy = new ArrayList<>(urls);
        Runnable cleanup = () -> copy.forEach(minioService::deleteObjectByUrl);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            cleanup.run();
        }
    }

    @Transactional
    public ProjectEntity createProject(ProjectEntity project, String userId) {
        // Prevent JPA entity mass-assignment (id injection / cross-tenant project hijacking)
        project.setId(null);
        if (project.getName() == null || project.getName().isBlank()) {
            throw new IllegalArgumentException("Tên dự án không được để trống");
        }
        project.setName(project.getName().trim());
        if (project.getStatus() == null || !ALLOWED_USER_PROJECT_STATUSES.contains(project.getStatus().toUpperCase(Locale.ROOT))) {
            project.setStatus("ACTIVE");
        } else {
            project.setStatus(project.getStatus().toUpperCase(Locale.ROOT));
        }

        // Enforce FREE plan limit based on Workspace Owner's subscription plan
        if (project.getWorkspaceId() != null) {
            UUID planOwnerId = null;
            if (workspaceRepository != null) {
                planOwnerId = workspaceRepository.findById(project.getWorkspaceId())
                        .map(WorkspaceEntity::getOwnerId)
                        .orElse(null);
            }
            if (planOwnerId == null && userId != null) {
                planOwnerId = UUID.fromString(userId);
            }
            if (planOwnerId != null) {
                userRepository.findById(planOwnerId).ifPresent(owner -> {
                    String plan = owner.getSubscriptionPlan() != null ? owner.getSubscriptionPlan() : "FREE";
                    boolean isSystemAdmin = "ADMIN".equalsIgnoreCase(owner.getSystemRole());
                    if (!isSystemAdmin && "FREE".equalsIgnoreCase(plan)) {
                        long currentProjects = projectRepository.countByWorkspaceId(project.getWorkspaceId());
                        if (currentProjects >= FREE_PLAN_MAX_PROJECTS_PER_WORKSPACE) {
                            throw new IllegalArgumentException(
                                    "Gói Miễn Phí (FREE) giới hạn tối đa " + FREE_PLAN_MAX_PROJECTS_PER_WORKSPACE +
                                    " Dự án trên mỗi Workspace. Vui lòng nâng cấp lên gói PRO hoặc ENTERPRISE để tạo không giới hạn."
                            );
                        }
                    }
                });
            }
        }

        project.setCreatedAt(LocalDateTime.now());
        project.setUpdatedAt(LocalDateTime.now());
        ProjectEntity saved = projectRepository.save(project);

        // Thêm tất cả các thành viên hiện tại của Workspace vào dự án mới này
        List<WorkspaceMemberEntity> wsMembers = workspaceMemberRepository.findByIdWorkspaceId(saved.getWorkspaceId());
        for (WorkspaceMemberEntity wm : wsMembers) {
            ProjectMemberId pmId = new ProjectMemberId(saved.getId(), wm.getId().getUserId());
            String role = (userId != null && wm.getId().getUserId().toString().equals(userId)) ? "ADMIN" : wm.getRole();
            projectMemberRepository.save(new ProjectMemberEntity(pmId, role, LocalDateTime.now()));
        }

        if (userId != null) {
            UUID creatorUuid = UUID.fromString(userId);
            ProjectMemberId pmId = new ProjectMemberId(saved.getId(), creatorUuid);
            if (!projectMemberRepository.existsById(pmId)) {
                projectMemberRepository.save(new ProjectMemberEntity(pmId, "ADMIN", LocalDateTime.now()));
            }
        }

        // Send notifications after commit so notification failure never rolls back project creation
        String creatorName = userId != null
                ? userRepository.findById(UUID.fromString(userId)).map(UserEntity::getFullname).orElse("Admin")
                : "Admin";
        String title = "Dự án mới được tạo";
        String content = creatorName + " đã tạo dự án mới \"" + saved.getName() + "\" trong Workspace.";
        List<String> recipientIds = wsMembers.stream()
                .map(wm -> wm.getId().getUserId().toString())
                .filter(id -> userId == null || !id.equals(userId))
                .toList();

        Runnable notify = () -> {
            for (String rId : recipientIds) {
                try {
                    notificationService.createNotification(rId, title, content, "PROJECT");
                } catch (Exception e) {
                    log.warn("Failed to send project creation notification: {}", e.getMessage());
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }

        return saved;
    }

    public List<ProjectEntity> getWorkspaceProjects(String workspaceId, String userId) {
        UUID wsUuid = UUID.fromString(workspaceId);
        UUID userUuid = UUID.fromString(userId);

        Optional<String> roleOpt = workspaceMemberRepository.findRoleByWorkspaceIdAndUserId(wsUuid, userUuid);
        if (roleOpt.isPresent()) {
            String role = roleOpt.get();
            if ("ADMIN".equalsIgnoreCase(role) || "MEMBER".equalsIgnoreCase(role)) {
                return projectRepository.findByWorkspaceId(wsUuid);
            } else {
                return projectMemberRepository.findUserProjectsInWorkspace(wsUuid, userUuid);
            }
        }

        return Collections.emptyList();
    }

    public ProjectEntity getProjectById(String projectId) {
        return projectRepository.findById(UUID.fromString(projectId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy dự án với ID: " + projectId));
    }

    @Transactional
    public ProjectEntity updateProject(ProjectEntity projectDetails) {
        ProjectEntity project = getProjectById(projectDetails.getId().toString());
        if (projectDetails.getName() != null) {
            if (projectDetails.getName().isBlank()) {
                throw new IllegalArgumentException("Tên dự án không được để trống");
            }
            project.setName(projectDetails.getName().trim());
        }
        if (projectDetails.getDescription() != null) {
            project.setDescription(projectDetails.getDescription());
        }
        if (projectDetails.getStatus() != null && !projectDetails.getStatus().isBlank()) {
            String nextStatus = projectDetails.getStatus().trim().toUpperCase(Locale.ROOT);
            if ("DELETION_PENDING".equalsIgnoreCase(project.getStatus()) && !"DELETION_PENDING".equals(nextStatus)) {
                throw new IllegalArgumentException("Dự án đang chờ phê duyệt xóa, không thể thay đổi trạng thái trực tiếp.");
            }
            if (!ALLOWED_USER_PROJECT_STATUSES.contains(nextStatus) && !"DELETION_PENDING".equals(nextStatus)) {
                throw new IllegalArgumentException("Trạng thái dự án không hợp lệ.");
            }
            project.setStatus(nextStatus);
        }
        project.setUpdatedAt(LocalDateTime.now());
        return projectRepository.save(project);
    }

    public List<ProjectFileEntity> getProjectFiles(String projectId) {
        List<ProjectFileEntity> files = projectFileRepository.findByProjectIdOrderByUploadedAtDesc(UUID.fromString(projectId));
        for (ProjectFileEntity f : files) {
            f.setUrl(refreshUrl(f.getUrl()));
        }
        return files;
    }

    public List<ProjectFileEntity> getProjectFilesFiltered(String projectId, String folderId) {
        UUID projId = UUID.fromString(projectId);
        List<ProjectFileEntity> files;
        if (folderId == null || folderId.trim().isEmpty() || "null".equalsIgnoreCase(folderId)) {
            files = projectFileRepository.findByProjectIdAndFolderIdIsNullOrderByUploadedAtDesc(projId);
        } else {
            files = projectFileRepository.findByProjectIdAndFolderIdOrderByUploadedAtDesc(projId, UUID.fromString(folderId));
        }
        for (ProjectFileEntity f : files) {
            f.setUrl(refreshUrl(f.getUrl()));
        }
        return files;
    }

    public List<ProjectFolderEntity> getProjectFolders(String projectId, String parentId) {
        UUID projId = UUID.fromString(projectId);
        if (parentId == null || parentId.trim().isEmpty() || "null".equalsIgnoreCase(parentId)) {
            return projectFolderRepository.findByProjectIdAndParentIdIsNull(projId);
        } else {
            return projectFolderRepository.findByProjectIdAndParentId(projId, UUID.fromString(parentId));
        }
    }

    @Transactional
    public ProjectFolderEntity createFolder(String projectId, String name, String parentId, String creatorId) {
        UUID projId = UUID.fromString(projectId);
        ProjectFolderEntity folder = new ProjectFolderEntity();
        folder.setProjectId(projId);
        folder.setName(name.trim());
        if (parentId != null && !parentId.trim().isEmpty() && !"null".equalsIgnoreCase(parentId)) {
            UUID parentUuid = UUID.fromString(parentId);
            ProjectFolderEntity parent = projectFolderRepository.findById(parentUuid)
                    .orElseThrow(() -> new IllegalArgumentException("Thư mục cha không tồn tại"));
            if (!projId.equals(parent.getProjectId())) {
                throw new IllegalArgumentException("Thư mục cha không thuộc dự án này");
            }
            folder.setParentId(parentUuid);
        }
        if (creatorId != null && !creatorId.trim().isEmpty() && !"null".equalsIgnoreCase(creatorId)) {
            folder.setCreatedBy(UUID.fromString(creatorId));
        }
        folder.setCreatedAt(LocalDateTime.now());
        return projectFolderRepository.save(folder);
    }

    @Transactional
    public void deleteFolder(String projectId, String folderId) {
        UUID fId = UUID.fromString(folderId);
        ProjectFolderEntity folder = projectFolderRepository.findById(fId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thư mục"));
        if (!folder.getProjectId().toString().equals(projectId)) {
            throw new IllegalArgumentException("Thư mục không thuộc dự án này");
        }
        List<String> urlsToDelete = new ArrayList<>();
        deleteFolderRecursive(fId, urlsToDelete);
        scheduleMinioCleanup(urlsToDelete);
    }

    @Transactional
    public void deleteFolder(String folderId) {
        List<String> urlsToDelete = new ArrayList<>();
        deleteFolderRecursive(UUID.fromString(folderId), urlsToDelete);
        scheduleMinioCleanup(urlsToDelete);
    }

    private void deleteFolderRecursive(UUID folderId, List<String> urlsToDelete) {
        Optional<ProjectFolderEntity> folderOpt = projectFolderRepository.findById(folderId);
        if (folderOpt.isEmpty()) return;
        UUID projectId = folderOpt.get().getProjectId();

        List<ProjectFolderEntity> subfolders = projectFolderRepository.findByProjectIdAndParentId(projectId, folderId);
        for (ProjectFolderEntity sub : subfolders) {
            deleteFolderRecursive(sub.getId(), urlsToDelete);
        }

        List<ProjectFileEntity> files = projectFileRepository.findByFolderId(folderId);
        files.forEach(f -> urlsToDelete.add(f.getUrl()));
        projectFileRepository.deleteAll(files);

        projectFolderRepository.deleteById(folderId);
    }

    @Transactional
    public ProjectFileEntity saveProjectFile(String projectId, ProjectFileEntity file, String uploaderId) {
        UUID projId = UUID.fromString(projectId);
        if (planEntitlementService != null) {
            planEntitlementService.requireStorageQuotaForProject(projId, Math.max(0L, file.getSize()));
        }
        // Prevent mass-assignment id hijacking
        file.setId(null);
        file.setProjectId(projId);
        if (file.getFolderId() != null) {
            ProjectFolderEntity folder = projectFolderRepository.findById(file.getFolderId())
                    .orElseThrow(() -> new IllegalArgumentException("Thư mục đích không tồn tại"));
            if (!projId.equals(folder.getProjectId())) {
                throw new IllegalArgumentException("Thư mục đích không thuộc dự án này");
            }
        }
        if (uploaderId != null) {
            file.setUploaderId(UUID.fromString(uploaderId));
        }
        file.setUploadedAt(LocalDateTime.now());
        return projectFileRepository.save(file);
    }

    @Transactional
    public void deleteProjectFile(String projectId, String fileId) {
        UUID fId = UUID.fromString(fileId);
        ProjectFileEntity file = projectFileRepository.findById(fId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tệp tin"));
        if (!file.getProjectId().toString().equals(projectId)) {
            throw new IllegalArgumentException("Tệp tin không thuộc dự án này");
        }
        String url = file.getUrl();
        projectFileRepository.deleteById(fId);
        scheduleMinioCleanup(List.of(url));
    }

    @Transactional
    public void deleteProjectFile(String fileId) {
        UUID fId = UUID.fromString(fileId);
        projectFileRepository.findById(fId).ifPresent(f -> {
            String url = f.getUrl();
            projectFileRepository.deleteById(fId);
            scheduleMinioCleanup(List.of(url));
        });
    }

    @Transactional
    public void deleteProject(String projectId) {
        ProjectEntity project = getProjectById(projectId);
        UUID projId = project.getId();

        List<String> urlsToDelete = new ArrayList<>();
        projectFileRepository.findByProjectIdOrderByUploadedAtDesc(projId)
                .forEach(f -> urlsToDelete.add(f.getUrl()));
        if (taskRepository != null && taskFileRepository != null) {
            List<UUID> taskIds = taskRepository.findByProjectId(projId).stream().map(TaskEntity::getId).toList();
            if (!taskIds.isEmpty()) {
                taskFileRepository.findByTaskIdInOrderByUploadedAtDesc(taskIds)
                        .forEach(tf -> urlsToDelete.add(tf.getUrl()));
            }
        }

        if (chatMessageRepository != null) {
            chatMessageRepository.deleteByTargetTypeAndTargetId("PROJECT", projId);
        }
        if (invitationRepository != null) {
            invitationRepository.deleteByTargetTypeAndTargetId("PROJECT", projId);
        }

        projectRepository.delete(project);
        scheduleMinioCleanup(urlsToDelete);
    }

    @Transactional(readOnly = true)
    public List<WorkspaceMemberDto> getProjectMembers(String projectId) {
        UUID pId = UUID.fromString(projectId);
        return projectMemberRepository.findProjectMembersWithDetails(pId);
    }

    @Transactional
    public ProjectDeletionRequestEntity createDeletionRequest(String projectId, String userId, String reason) {
        ProjectEntity project = getProjectById(projectId);

        List<ProjectDeletionRequestEntity> existingPending =
                projectDeletionRequestRepository.findByProjectIdAndStatus(project.getId(), "PENDING");
        if (!existingPending.isEmpty()) {
            throw new IllegalArgumentException("Dự án này đã có một yêu cầu xóa đang chờ phê duyệt.");
        }

        project.setStatus("DELETION_PENDING");
        project.setUpdatedAt(LocalDateTime.now());
        projectRepository.save(project);

        ProjectDeletionRequestEntity request = new ProjectDeletionRequestEntity();
        request.setProjectId(project.getId());
        request.setRequesterId(UUID.fromString(userId));
        request.setReason(reason);
        request.setStatus("PENDING");
        request.setCreatedAt(LocalDateTime.now());
        ProjectDeletionRequestEntity savedRequest = projectDeletionRequestRepository.save(request);

        String requesterName = userRepository.findById(UUID.fromString(userId))
                .map(UserEntity::getFullname).orElse("Admin Dự án");
        List<String> adminIds = workspaceMemberRepository.findByIdWorkspaceId(project.getWorkspaceId()).stream()
                .filter(wm -> "ADMIN".equalsIgnoreCase(wm.getRole()))
                .map(wm -> wm.getId().getUserId().toString())
                .toList();
        String projName = project.getName();

        Runnable notify = () -> {
            for (String adminId : adminIds) {
                try {
                    notificationService.createNotification(
                            adminId,
                            "Yêu cầu xóa dự án cần phê duyệt",
                            requesterName + " đã gửi yêu cầu xóa dự án \"" + projName + "\". Vui lòng phê duyệt.",
                            "PROJECT"
                    );
                } catch (Exception e) {
                    log.warn("Failed to send deletion request notification: {}", e.getMessage());
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }

        return savedRequest;
    }

    public List<ProjectDeletionRequestEntity> getPendingDeletionRequests(String workspaceId) {
        return projectDeletionRequestRepository.findByWorkspaceIdAndStatus(UUID.fromString(workspaceId), "PENDING");
    }

    @Transactional
    public void approveDeletionRequest(String requestId, String adminId) {
        ProjectDeletionRequestEntity request = projectDeletionRequestRepository.findById(UUID.fromString(requestId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu xóa dự án"));

        if (!"PENDING".equals(request.getStatus())) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý");
        }

        ProjectEntity project = getProjectById(request.getProjectId().toString());
        UUID wsId = project.getWorkspaceId();
        workspaceMemberRepository.findById(new WorkspaceMemberId(wsId, UUID.fromString(adminId)))
                .filter(m -> "ADMIN".equalsIgnoreCase(m.getRole()))
                .orElseThrow(() -> new IllegalArgumentException("Chỉ Admin Workspace mới có quyền phê duyệt yêu cầu này"));

        String requesterId = request.getRequesterId().toString();
        String projectName = project.getName();

        deleteProject(project.getId().toString());

        Runnable notify = () -> {
            try {
                notificationService.createNotification(
                        requesterId,
                        "Yêu cầu xóa dự án đã được chấp thuận",
                        "Yêu cầu xóa dự án \"" + projectName + "\" của bạn đã được Admin Workspace phê duyệt và thực hiện.",
                        "PROJECT"
                );
            } catch (Exception e) {
                log.warn("Failed to send deletion approval notification: {}", e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }
    }

    @Transactional
    public void rejectDeletionRequest(String requestId, String adminId) {
        ProjectDeletionRequestEntity request = projectDeletionRequestRepository.findById(UUID.fromString(requestId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu xóa dự án"));

        if (!"PENDING".equals(request.getStatus())) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý");
        }

        ProjectEntity project = getProjectById(request.getProjectId().toString());
        UUID wsId = project.getWorkspaceId();
        workspaceMemberRepository.findById(new WorkspaceMemberId(wsId, UUID.fromString(adminId)))
                .filter(m -> "ADMIN".equalsIgnoreCase(m.getRole()))
                .orElseThrow(() -> new IllegalArgumentException("Chỉ Admin Workspace mới có quyền từ chối yêu cầu này"));

        request.setStatus("REJECTED");
        projectDeletionRequestRepository.save(request);

        List<ProjectDeletionRequestEntity> remainingPending =
                projectDeletionRequestRepository.findByProjectIdAndStatus(project.getId(), "PENDING");
        if (remainingPending.isEmpty() && "DELETION_PENDING".equalsIgnoreCase(project.getStatus())) {
            project.setStatus("ACTIVE");
            project.setUpdatedAt(LocalDateTime.now());
            projectRepository.save(project);
        }

        String requesterId = request.getRequesterId().toString();
        String projectName = project.getName();
        Runnable notify = () -> {
            try {
                notificationService.createNotification(
                        requesterId,
                        "Yêu cầu xóa dự án bị từ chối",
                        "Yêu cầu xóa dự án \"" + projectName + "\" của bạn đã bị Admin Workspace từ chối.",
                        "PROJECT"
                );
            } catch (Exception e) {
                log.warn("Failed to send deletion rejection notification: {}", e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }
    }

    public boolean isWorkspaceAdmin(String workspaceId, String userId) {
        return workspaceMemberRepository.findById(new WorkspaceMemberId(UUID.fromString(workspaceId), UUID.fromString(userId)))
                .map(m -> "ADMIN".equalsIgnoreCase(m.getRole()))
                .orElse(false);
    }
}
