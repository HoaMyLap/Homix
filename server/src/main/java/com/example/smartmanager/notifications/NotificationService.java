package com.example.smartmanager.notifications;

import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectMemberEntity;
import com.example.smartmanager.projects.ProjectMemberId;
import com.example.smartmanager.projects.ProjectMemberRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceEntity;
import com.example.smartmanager.workspaces.WorkspaceMemberEntity;
import com.example.smartmanager.workspaces.WorkspaceMemberId;
import com.example.smartmanager.workspaces.WorkspaceMemberPermissionRepository;
import com.example.smartmanager.workspaces.WorkspaceMemberRepository;
import com.example.smartmanager.workspaces.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "MEMBER", "VIEWER");

    private final NotificationRepository notificationRepository;
    private final InvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Autowired(required = false)
    private WorkspaceMemberPermissionRepository workspaceMemberPermissionRepository;

    private void broadcastAfterCommit(String destination, Object payload) {
        Runnable send = () -> {
            try {
                messagingTemplate.convertAndSend(destination, payload);
            } catch (Exception e) {
                log.warn("Failed to broadcast STOMP message to {}: {}", destination, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    public List<NotificationEntity> getUserNotifications(String userId) {
        List<NotificationEntity> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(UUID.fromString(userId));
        Set<UUID> invIds = new HashSet<>();
        for (NotificationEntity n : list) {
            if (n.getInvitationId() != null) {
                invIds.add(n.getInvitationId());
            }
        }
        if (!invIds.isEmpty()) {
            Map<UUID, String> statusById = new HashMap<>();
            for (InvitationEntity inv : invitationRepository.findAllById(invIds)) {
                statusById.put(inv.getId(), inv.getStatus());
            }
            for (NotificationEntity n : list) {
                if (n.getInvitationId() != null && statusById.containsKey(n.getInvitationId())) {
                    n.setInvitationStatus(statusById.get(n.getInvitationId()));
                }
            }
        }
        return list;
    }

    @Transactional
    public NotificationEntity markAsRead(String notificationId, String userId) {
        NotificationEntity notification = notificationRepository.findById(UUID.fromString(notificationId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo"));
        if (!notification.getUserId().toString().equals(userId)) {
            throw new SecurityException("Bạn không có quyền truy cập thông báo này");
        }
        notification.setIsRead(true);
        return notificationRepository.save(notification);
    }

    @Transactional
    public void markAllAsRead(String userId) {
        List<NotificationEntity> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(UUID.fromString(userId));
        List<NotificationEntity> toUpdate = new ArrayList<>();
        for (NotificationEntity n : list) {
            if (!Boolean.TRUE.equals(n.getIsRead())) {
                n.setIsRead(true);
                toUpdate.add(n);
            }
        }
        if (!toUpdate.isEmpty()) {
            notificationRepository.saveAll(toUpdate);
        }
    }

    @Transactional
    public NotificationEntity createNotification(String userId, String title, String content, String type) {
        return createNotificationWithNav(userId, title, content, type, null, null, null, null);
    }

    @Transactional
    public NotificationEntity createNotificationWithInvitation(String userId, String title, String content, String type, UUID invitationId) {
        return createNotificationWithNav(userId, title, content, type, invitationId, null, null, null);
    }

    @Transactional
    public NotificationEntity createNotificationWithNav(String userId, String title, String content, String type, UUID invitationId, UUID projectId, UUID taskId, UUID commentId) {
        NotificationEntity notification = new NotificationEntity();
        notification.setUserId(UUID.fromString(userId));
        notification.setTitle(title);
        notification.setContent(content);
        notification.setIsRead(false);
        notification.setType(type);
        notification.setInvitationId(invitationId);
        notification.setProjectId(projectId);
        notification.setTaskId(taskId);
        notification.setCommentId(commentId);
        notification.setCreatedAt(LocalDateTime.now());

        NotificationEntity saved = notificationRepository.save(notification);
        broadcastAfterCommit("/topic/notifications/" + userId, saved);
        return saved;
    }

    /**
     * Gửi lời mời gia nhập Workspace hoặc Dự án (Chỉ Admin được gửi)
     */
    @Transactional
    public void inviteUser(InviteUserRequest req, String inviterId) {
        UserEntity inviter = userRepository.findById(UUID.fromString(inviterId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng gửi lời mời"));

        String normalizedEmail = req.getEmail() != null ? req.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        UserEntity invitee = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .or(() -> userRepository.findByEmail(req.getEmail()))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + req.getEmail()));

        if (inviter.getId().equals(invitee.getId())) {
            throw new IllegalArgumentException("Bạn không thể tự mời chính mình");
        }

        String normalizedRole = req.getRole() != null && !req.getRole().isBlank()
                ? req.getRole().trim().toUpperCase(Locale.ROOT)
                : "MEMBER";
        if (!VALID_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, MEMBER hoặc VIEWER.");
        }

        String targetType = req.getTargetType() != null ? req.getTargetType().trim().toUpperCase(Locale.ROOT) : "";
        String targetName;
        UUID targetUuid = UUID.fromString(req.getTargetId());

        if ("WORKSPACE".equals(targetType)) {
            WorkspaceEntity ws = workspaceRepository.findById(targetUuid)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy Workspace"));
            targetName = ws.getName();

            Optional<WorkspaceMemberEntity> existing = workspaceMemberRepository.findById(new WorkspaceMemberId(ws.getId(), invitee.getId()));
            if (existing.isPresent()) {
                throw new IllegalArgumentException("Người dùng " + invitee.getEmail() + " đã là thành viên của Workspace này");
            }
        } else if ("PROJECT".equals(targetType)) {
            ProjectEntity proj = projectRepository.findById(targetUuid)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy Dự án"));
            targetName = proj.getName();

            Optional<ProjectMemberEntity> existingProjMember = projectMemberRepository.findById(new ProjectMemberId(proj.getId(), invitee.getId()));
            if (existingProjMember.isPresent()) {
                throw new IllegalArgumentException("Người dùng " + invitee.getEmail() + " đã có quyền truy cập dự án này");
            }
        } else {
            throw new IllegalArgumentException("Loại mục tiêu mời không hợp lệ (Phải là WORKSPACE hoặc PROJECT)");
        }

        if (invitationRepository.findByTargetTypeAndTargetIdAndInviteeIdAndTypeAndStatus(
                targetType, targetUuid, invitee.getId(), "INVITATION", "PENDING").isPresent()) {
            throw new IllegalArgumentException("Đã có lời mời đang chờ phản hồi cho người dùng " + invitee.getEmail());
        }

        InvitationEntity invitation = new InvitationEntity();
        invitation.setTargetType(targetType);
        invitation.setTargetId(targetUuid);
        invitation.setInviterId(inviter.getId());
        invitation.setInviteeId(invitee.getId());
        invitation.setRole(normalizedRole);
        invitation.setType("INVITATION");
        invitation.setStatus("PENDING");
        invitation.setCreatedAt(LocalDateTime.now());
        invitation.setUpdatedAt(LocalDateTime.now());

        InvitationEntity savedInv = invitationRepository.save(invitation);

        String title = "Lời mời tham gia " + ("WORKSPACE".equals(targetType) ? "Workspace" : "Dự án");
        String content = inviter.getFullname() + " đã mời bạn tham gia " +
                ("WORKSPACE".equals(targetType) ? "Workspace" : "Dự án") +
                " \"" + targetName + "\" với vai trò " + invitation.getRole() + ".";

        createNotificationWithInvitation(invitee.getId().toString(), title, content, "INVITATION", savedInv.getId());
    }

    /**
     * Người dùng Đồng ý / Từ chối lời mời
     */
    @Transactional
    public NotificationEntity respondInvitation(String notificationId, String action, String currentUserId) {
        NotificationEntity notification = notificationRepository.findById(UUID.fromString(notificationId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo"));

        if (!notification.getUserId().toString().equals(currentUserId)) {
            throw new IllegalArgumentException("Bạn không có quyền phản hồi thông báo này");
        }

        if (notification.getInvitationId() == null) {
            throw new IllegalArgumentException("Thông báo này không chứa lời mời hợp lệ");
        }

        InvitationEntity invitation = invitationRepository.findById(notification.getInvitationId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông tin lời mời"));

        // Strictly prevent cross-type confusion between INVITATION and LEAVE_REQUEST
        if (!"INVITATION".equalsIgnoreCase(invitation.getType())) {
            throw new IllegalArgumentException("Thông báo này không phải lời mời tham gia.");
        }
        UUID userUuid = UUID.fromString(currentUserId);
        if (!userUuid.equals(invitation.getInviteeId())) {
            throw new IllegalArgumentException("Bạn không phải người nhận lời mời này.");
        }
        if (!"PENDING".equalsIgnoreCase(invitation.getStatus())) {
            throw new IllegalArgumentException("Lời mời này đã được xử lý trước đó");
        }

        UserEntity user = userRepository.findById(userUuid)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản người dùng"));

        boolean isAccept = "ACCEPT".equalsIgnoreCase(action);
        String targetName;
        UUID workspaceIdToJoin = invitation.getTargetId();

        if ("PROJECT".equalsIgnoreCase(invitation.getTargetType())) {
            Optional<ProjectEntity> projOpt = projectRepository.findById(invitation.getTargetId());
            if (projOpt.isEmpty()) {
                if (isAccept) {
                    throw new IllegalArgumentException("Dự án được mời không còn tồn tại.");
                }
                targetName = "Dự án đã bị xóa";
            } else {
                targetName = projOpt.get().getName();
                workspaceIdToJoin = projOpt.get().getWorkspaceId();
            }
        } else {
            Optional<WorkspaceEntity> wsOpt = workspaceRepository.findById(invitation.getTargetId());
            if (wsOpt.isEmpty()) {
                if (isAccept) {
                    throw new IllegalArgumentException("Workspace được mời không còn tồn tại.");
                }
                targetName = "Workspace đã bị xóa";
            } else {
                targetName = wsOpt.get().getName();
            }
        }

        if (isAccept) {
            invitation.setStatus("ACCEPTED");
            invitation.setUpdatedAt(LocalDateTime.now());
            invitationRepository.save(invitation);

            if ("PROJECT".equalsIgnoreCase(invitation.getTargetType())) {
                WorkspaceMemberId memberId = new WorkspaceMemberId(workspaceIdToJoin, user.getId());
                if (!workspaceMemberRepository.existsById(memberId)) {
                    workspaceMemberRepository.save(new WorkspaceMemberEntity(memberId, "VIEWER", LocalDateTime.now()));
                }
                ProjectMemberId pmId = new ProjectMemberId(invitation.getTargetId(), user.getId());
                if (!projectMemberRepository.existsById(pmId)) {
                    projectMemberRepository.save(new ProjectMemberEntity(pmId, invitation.getRole(), LocalDateTime.now()));
                }

                Map<String, Object> payload = new HashMap<>();
                payload.put("userId", user.getId().toString());
                payload.put("email", user.getEmail());
                payload.put("fullname", user.getFullname());
                payload.put("avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "");
                payload.put("role", invitation.getRole());

                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "ADD_MEMBER");
                socketMsg.put("projectId", invitation.getTargetId().toString());
                socketMsg.put("payload", payload);
                broadcastAfterCommit("/topic/projects/" + invitation.getTargetId(), socketMsg);

                List<ProjectMemberEntity> pMembers = projectMemberRepository.findByIdProjectId(invitation.getTargetId());
                for (ProjectMemberEntity pm : pMembers) {
                    if (!pm.getId().getUserId().equals(user.getId()) && !pm.getId().getUserId().equals(invitation.getInviterId())) {
                        createNotification(
                                pm.getId().getUserId().toString(),
                                "Thành viên mới tham gia dự án",
                                user.getFullname() + " đã đồng ý tham gia dự án \"" + targetName + "\".",
                                "WORKSPACE"
                        );
                    }
                }
            } else {
                WorkspaceMemberId memberId = new WorkspaceMemberId(workspaceIdToJoin, user.getId());
                if (!workspaceMemberRepository.existsById(memberId)) {
                    workspaceMemberRepository.save(new WorkspaceMemberEntity(memberId, invitation.getRole(), LocalDateTime.now()));
                }

                List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(workspaceIdToJoin);
                for (ProjectEntity p : allProjects) {
                    ProjectMemberId pmId = new ProjectMemberId(p.getId(), user.getId());
                    if (!projectMemberRepository.existsById(pmId)) {
                        projectMemberRepository.save(new ProjectMemberEntity(pmId, invitation.getRole(), LocalDateTime.now()));
                    }
                }

                Map<String, Object> payload = new HashMap<>();
                payload.put("userId", user.getId().toString());
                payload.put("email", user.getEmail());
                payload.put("fullname", user.getFullname());
                payload.put("avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "");
                payload.put("role", invitation.getRole());

                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "ADD_MEMBER");
                socketMsg.put("workspaceId", workspaceIdToJoin.toString());
                socketMsg.put("payload", payload);
                broadcastAfterCommit("/topic/workspaces/" + workspaceIdToJoin, socketMsg);

                for (ProjectEntity p : allProjects) {
                    Map<String, Object> pSocketMsg = new HashMap<>();
                    pSocketMsg.put("action", "ADD_MEMBER");
                    pSocketMsg.put("projectId", p.getId().toString());
                    pSocketMsg.put("payload", payload);
                    broadcastAfterCommit("/topic/projects/" + p.getId(), pSocketMsg);
                }

                List<WorkspaceMemberEntity> wsMembers = workspaceMemberRepository.findByIdWorkspaceId(workspaceIdToJoin);
                for (WorkspaceMemberEntity wm : wsMembers) {
                    if (!wm.getId().getUserId().equals(user.getId()) && !wm.getId().getUserId().equals(invitation.getInviterId())) {
                        createNotification(
                                wm.getId().getUserId().toString(),
                                "Thành viên mới tham gia Workspace",
                                user.getFullname() + " đã đồng ý tham gia Workspace \"" + targetName + "\".",
                                "WORKSPACE"
                        );
                    }
                }
            }

            createNotification(
                    invitation.getInviterId().toString(),
                    "Lời mời đã được chấp nhận",
                    user.getFullname() + " đã đồng ý tham gia " +
                            ("WORKSPACE".equalsIgnoreCase(invitation.getTargetType()) ? "Workspace" : "Dự án") +
                            " \"" + targetName + "\".",
                    "WORKSPACE"
            );
        } else {
            invitation.setStatus("REJECTED");
            invitation.setUpdatedAt(LocalDateTime.now());
            invitationRepository.save(invitation);

            createNotification(
                    invitation.getInviterId().toString(),
                    "Lời mời bị từ chối",
                    user.getFullname() + " đã từ chối tham gia " +
                            ("WORKSPACE".equalsIgnoreCase(invitation.getTargetType()) ? "Workspace" : "Dự án") +
                            " \"" + targetName + "\".",
                    "WORKSPACE"
            );
        }

        notification.setIsRead(true);
        NotificationEntity saved = notificationRepository.save(notification);
        saved.setInvitationStatus(invitation.getStatus());
        return saved;
    }

    /**
     * Người dùng tạo yêu cầu rời Workspace hoặc Dự án
     */
    @Transactional
    public void requestLeave(LeaveRequest req, String currentUserId) {
        UUID userUuid = UUID.fromString(currentUserId);
        UserEntity user = userRepository.findById(userUuid)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng"));

        String targetType = req.getTargetType() != null ? req.getTargetType().trim().toUpperCase(Locale.ROOT) : "";
        UUID targetUuid = UUID.fromString(req.getTargetId());
        String targetName;
        UUID workspaceId;

        if ("WORKSPACE".equals(targetType)) {
            workspaceId = targetUuid;
            WorkspaceEntity ws = workspaceRepository.findById(workspaceId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy Workspace"));
            if (ws.getOwnerId() != null && ws.getOwnerId().equals(userUuid)) {
                throw new IllegalArgumentException("Chủ sở hữu (Owner) không thể gửi yêu cầu rời khỏi Workspace của chính mình.");
            }
            if (!workspaceMemberRepository.existsById(new WorkspaceMemberId(workspaceId, userUuid))) {
                throw new IllegalArgumentException("Bạn không phải là thành viên của Workspace này.");
            }
            targetName = ws.getName();
        } else if ("PROJECT".equals(targetType)) {
            ProjectEntity proj = projectRepository.findById(targetUuid)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy Dự án"));
            if (!projectMemberRepository.existsById(new ProjectMemberId(targetUuid, userUuid))) {
                throw new IllegalArgumentException("Bạn không phải là thành viên của Dự án này.");
            }
            workspaceId = proj.getWorkspaceId();
            targetName = proj.getName();
        } else {
            throw new IllegalArgumentException("Loại mục tiêu rời không hợp lệ");
        }

        List<UUID> adminIds = workspaceMemberRepository.findAdminUserIdsByWorkspaceId(workspaceId);
        if ("WORKSPACE".equals(targetType) && adminIds.contains(user.getId()) && adminIds.size() == 1) {
            throw new IllegalArgumentException("Bạn là Admin duy nhất của Workspace này. Bạn cần chuyển quyền Admin cho thành viên khác trước khi rời!");
        }

        if (invitationRepository.findByTargetTypeAndTargetIdAndInviteeIdAndTypeAndStatus(
                targetType, targetUuid, user.getId(), "LEAVE_REQUEST", "PENDING").isPresent()) {
            throw new IllegalArgumentException("Bạn đã gửi yêu cầu rời trước đó và đang chờ Admin phê duyệt.");
        }

        InvitationEntity leaveReq = new InvitationEntity();
        leaveReq.setTargetType(targetType);
        leaveReq.setTargetId(targetUuid);
        leaveReq.setInviterId(user.getId());
        leaveReq.setInviteeId(user.getId());
        leaveReq.setRole("MEMBER");
        leaveReq.setType("LEAVE_REQUEST");
        leaveReq.setStatus("PENDING");
        leaveReq.setCreatedAt(LocalDateTime.now());
        leaveReq.setUpdatedAt(LocalDateTime.now());

        InvitationEntity savedReq = invitationRepository.save(leaveReq);

        String title = "Yêu cầu rời " + ("WORKSPACE".equals(targetType) ? "Workspace" : "Dự án");
        String content = user.getFullname() + " (" + user.getEmail() + ") đã gửi yêu cầu rời khỏi " +
                ("WORKSPACE".equals(targetType) ? "Workspace" : "Dự án") +
                " \"" + targetName + "\". Vui lòng xem xét phê duyệt.";

        for (UUID adminId : adminIds) {
            if (!adminId.equals(user.getId())) {
                createNotificationWithInvitation(adminId.toString(), title, content, "LEAVE_REQUEST", savedReq.getId());
            }
        }
    }

    /**
     * Admin duyệt hoặc từ chối yêu cầu rời
     */
    @Transactional
    public NotificationEntity respondLeaveRequest(String notificationId, String action, String adminUserId) {
        NotificationEntity notification = notificationRepository.findById(UUID.fromString(notificationId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thông báo"));

        if (!notification.getUserId().toString().equals(adminUserId)) {
            throw new IllegalArgumentException("Bạn không có quyền xử lý yêu cầu này");
        }

        if (notification.getInvitationId() == null) {
            throw new IllegalArgumentException("Thông báo không chứa yêu cầu rời hợp lệ");
        }

        InvitationEntity leaveReq = invitationRepository.findById(notification.getInvitationId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu rời"));

        // Strictly enforce LEAVE_REQUEST type (closes critical cross-type confusion attack!)
        if (!"LEAVE_REQUEST".equalsIgnoreCase(leaveReq.getType())) {
            throw new IllegalArgumentException("Thông báo này không phải yêu cầu rời khỏi nhóm.");
        }

        if (!"PENDING".equalsIgnoreCase(leaveReq.getStatus())) {
            throw new IllegalArgumentException("Yêu cầu này đã được xử lý trước đó");
        }

        UserEntity requestingUser = userRepository.findById(leaveReq.getInviterId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người yêu cầu rời"));
        String targetName;
        UUID workspaceIdToLeave = leaveReq.getTargetId();
        WorkspaceEntity workspace;

        if ("PROJECT".equalsIgnoreCase(leaveReq.getTargetType())) {
            ProjectEntity proj = projectRepository.findById(leaveReq.getTargetId())
                    .orElseThrow(() -> new IllegalArgumentException("Dự án không còn tồn tại"));
            targetName = proj.getName();
            workspaceIdToLeave = proj.getWorkspaceId();
            workspace = workspaceRepository.findById(workspaceIdToLeave).orElse(null);
        } else {
            workspace = workspaceRepository.findById(leaveReq.getTargetId())
                    .orElseThrow(() -> new IllegalArgumentException("Workspace không còn tồn tại"));
            targetName = workspace.getName();
        }

        // Re-verify caller is STILL an active Workspace ADMIN
        UUID adminUuid = UUID.fromString(adminUserId);
        boolean isCurrentAdmin = workspaceMemberRepository.findById(new WorkspaceMemberId(workspaceIdToLeave, adminUuid))
                .map(m -> "ADMIN".equalsIgnoreCase(m.getRole()))
                .orElse(false);
        if (!isCurrentAdmin) {
            throw new IllegalArgumentException("Chỉ Admin Workspace hiện tại mới có quyền xử lý yêu cầu rời.");
        }

        if ("APPROVE".equalsIgnoreCase(action)) {
            if ("WORKSPACE".equalsIgnoreCase(leaveReq.getTargetType())
                    && workspace != null && workspace.getOwnerId() != null
                    && workspace.getOwnerId().equals(requestingUser.getId())) {
                throw new IllegalArgumentException("Không thể gỡ Chủ sở hữu (Owner) khỏi Workspace.");
            }

            leaveReq.setStatus("APPROVED");
            leaveReq.setUpdatedAt(LocalDateTime.now());
            invitationRepository.save(leaveReq);

            if ("PROJECT".equalsIgnoreCase(leaveReq.getTargetType())) {
                ProjectMemberId pmId = new ProjectMemberId(leaveReq.getTargetId(), requestingUser.getId());
                if (projectMemberRepository.existsById(pmId)) {
                    projectMemberRepository.deleteById(pmId);
                }

                Map<String, Object> payload = Map.of("userId", requestingUser.getId().toString());
                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "REMOVE_MEMBER");
                socketMsg.put("projectId", leaveReq.getTargetId().toString());
                socketMsg.put("payload", payload);
                broadcastAfterCommit("/topic/projects/" + leaveReq.getTargetId(), socketMsg);

                List<ProjectMemberEntity> pMembers = projectMemberRepository.findByIdProjectId(leaveReq.getTargetId());
                for (ProjectMemberEntity pm : pMembers) {
                    if (!pm.getId().getUserId().equals(requestingUser.getId())) {
                        createNotification(
                                pm.getId().getUserId().toString(),
                                "Thành viên đã rời dự án",
                                requestingUser.getFullname() + " đã rời khỏi dự án \"" + targetName + "\".",
                                "WORKSPACE"
                        );
                    }
                }
            } else {
                WorkspaceMemberId wsMemberId = new WorkspaceMemberId(workspaceIdToLeave, requestingUser.getId());
                if (workspaceMemberRepository.existsById(wsMemberId)) {
                    workspaceMemberRepository.deleteById(wsMemberId);
                }
                if (workspaceMemberPermissionRepository != null) {
                    workspaceMemberPermissionRepository.deleteByIdWorkspaceIdAndIdUserId(workspaceIdToLeave, requestingUser.getId());
                }

                List<ProjectEntity> allProjects = projectRepository.findByWorkspaceId(workspaceIdToLeave);
                for (ProjectEntity p : allProjects) {
                    ProjectMemberId pmId = new ProjectMemberId(p.getId(), requestingUser.getId());
                    if (projectMemberRepository.existsById(pmId)) {
                        projectMemberRepository.deleteById(pmId);
                    }
                }

                Map<String, Object> payload = Map.of("userId", requestingUser.getId().toString());
                Map<String, Object> socketMsg = new HashMap<>();
                socketMsg.put("action", "REMOVE_MEMBER");
                socketMsg.put("workspaceId", workspaceIdToLeave.toString());
                socketMsg.put("payload", payload);
                broadcastAfterCommit("/topic/workspaces/" + workspaceIdToLeave, socketMsg);

                for (ProjectEntity p : allProjects) {
                    Map<String, Object> pSocketMsg = new HashMap<>();
                    pSocketMsg.put("action", "REMOVE_MEMBER");
                    pSocketMsg.put("projectId", p.getId().toString());
                    pSocketMsg.put("payload", payload);
                    broadcastAfterCommit("/topic/projects/" + p.getId(), pSocketMsg);
                }

                List<WorkspaceMemberEntity> wsMembers = workspaceMemberRepository.findByIdWorkspaceId(workspaceIdToLeave);
                for (WorkspaceMemberEntity wm : wsMembers) {
                    if (!wm.getId().getUserId().equals(requestingUser.getId())) {
                        createNotification(
                                wm.getId().getUserId().toString(),
                                "Thành viên đã rời Workspace",
                                requestingUser.getFullname() + " đã rời khỏi Workspace \"" + targetName + "\".",
                                "WORKSPACE"
                        );
                    }
                }
            }

            createNotification(
                    requestingUser.getId().toString(),
                    "Yêu cầu rời đã được duyệt",
                    "Yêu cầu rời " + ("WORKSPACE".equalsIgnoreCase(leaveReq.getTargetType()) ? "Workspace" : "Dự án") +
                            " \"" + targetName + "\" của bạn đã được Admin chấp nhận.",
                    "WORKSPACE"
            );
        } else {
            leaveReq.setStatus("REJECTED_LEAVE");
            leaveReq.setUpdatedAt(LocalDateTime.now());
            invitationRepository.save(leaveReq);

            createNotification(
                    requestingUser.getId().toString(),
                    "Yêu cầu rời bị từ chối",
                    "Yêu cầu rời " + ("WORKSPACE".equalsIgnoreCase(leaveReq.getTargetType()) ? "Workspace" : "Dự án") +
                            " \"" + targetName + "\" của bạn đã bị Admin từ chối.",
                    "WORKSPACE"
            );
        }

        notification.setIsRead(true);
        NotificationEntity savedNotif = notificationRepository.save(notification);
        savedNotif.setInvitationStatus(leaveReq.getStatus());

        List<NotificationEntity> relatedNotifs = notificationRepository.findByInvitationId(leaveReq.getId());
        for (NotificationEntity rn : relatedNotifs) {
            if (!Boolean.TRUE.equals(rn.getIsRead())) {
                rn.setIsRead(true);
                notificationRepository.save(rn);
            }
        }
        return savedNotif;
    }

    public Map<String, Object> inviteUsersBatch(BatchInviteUserRequest req, String inviterId) {
        if (req.getEmails() == null || req.getEmails().isEmpty()) {
            throw new IllegalArgumentException("Danh sách email không được để trống");
        }
        int sentCount = 0;
        List<Map<String, String>> failed = new ArrayList<>();
        for (String email : req.getEmails()) {
            if (email == null || email.isBlank()) continue;
            InviteUserRequest singleReq = new InviteUserRequest();
            singleReq.setTargetType(req.getTargetType());
            singleReq.setTargetId(req.getTargetId());
            singleReq.setRole(req.getRole());
            singleReq.setEmail(email.trim());
            try {
                inviteUser(singleReq, inviterId);
                sentCount++;
            } catch (Exception e) {
                failed.add(Map.of("email", email.trim(), "reason", e.getMessage() != null ? e.getMessage() : "Lỗi không xác định"));
            }
        }
        Map<String, Object> res = new HashMap<>();
        res.put("message", "Đã gửi thành công " + sentCount + " lời mời.");
        res.put("sentCount", sentCount);
        res.put("failed", failed);
        return res;
    }
}
