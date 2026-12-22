package com.example.smartmanager.comments;

import com.example.smartmanager.auth.SecurityService;
import com.example.smartmanager.minio.MinioService;
import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectMemberEntity;
import com.example.smartmanager.projects.ProjectMemberId;
import com.example.smartmanager.projects.ProjectMemberRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskLogEntity;
import com.example.smartmanager.tasks.TaskLogRepository;
import com.example.smartmanager.tasks.TaskMessage;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceMemberEntity;
import com.example.smartmanager.workspaces.WorkspaceMemberId;
import com.example.smartmanager.workspaces.WorkspaceMemberRepository;
import com.example.smartmanager.workspaces.WorkspaceRoleEntity;
import com.example.smartmanager.workspaces.WorkspaceRoleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class CommentService {

    private final CommentRepository commentRepository;
    private final TaskLogRepository taskLogRepository;
    private final TaskRepository taskRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationService notificationService;
    private final RedisTemplate<String, Object> redisTemplate;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceRoleRepository workspaceRoleRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private SecurityService securityService;

    @Autowired(required = false)
    private MinioService minioService;

    public CommentService(
            CommentRepository commentRepository,
            TaskLogRepository taskLogRepository,
            TaskRepository taskRepository,
            SimpMessagingTemplate messagingTemplate,
            NotificationService notificationService,
            @Qualifier("redisTemplate") RedisTemplate<String, Object> redisTemplate,
            UserRepository userRepository,
            ProjectRepository projectRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            WorkspaceRoleRepository workspaceRoleRepository,
            ProjectMemberRepository projectMemberRepository) {
        this.commentRepository = commentRepository;
        this.taskLogRepository = taskLogRepository;
        this.taskRepository = taskRepository;
        this.messagingTemplate = messagingTemplate;
        this.notificationService = notificationService;
        this.redisTemplate = redisTemplate;
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.workspaceRoleRepository = workspaceRoleRepository;
        this.projectMemberRepository = projectMemberRepository;
    }

    private void broadcastProjectMessage(String projectId, TaskMessage message) {
        Runnable send = () -> {
            try {
                messagingTemplate.convertAndSend("/topic/projects/" + projectId, message);
            } catch (Exception e) {
                log.warn("Failed to broadcast comment websocket message: {}", e.getMessage());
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

    private String refreshAttachmentUrlInContent(String content) {
        if (minioService == null || content == null || !content.startsWith("{") || !content.endsWith("}")) {
            return content;
        }
        try {
            JsonNode node = objectMapper.readTree(content);
            if (node instanceof ObjectNode obj && obj.has("fileUrl")) {
                String oldUrl = obj.path("fileUrl").asText("");
                if (oldUrl.contains("documents/")) {
                    obj.put("fileUrl", minioService.refreshPresignedUrlIfNeeded(oldUrl));
                    return objectMapper.writeValueAsString(obj);
                }
            }
        } catch (Exception ignored) {
        }
        return content;
    }

    private void assertTaskAccess(UUID taskId, String userId, String requiredRole) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy công việc tương ứng"));
        if (securityService != null && task.getProjectId() != null) {
            if (!securityService.hasProjectRoleForUser(task.getProjectId(), UUID.fromString(userId), requiredRole)) {
                throw new AccessDeniedException("Bạn không có quyền truy cập bình luận trong công việc này.");
            }
        }
    }

    public void setViewingDiscussion(String taskId, String userId, boolean viewing) {
        String key = "task:viewer:" + taskId + ":" + userId;
        try {
            if (viewing) {
                redisTemplate.opsForValue().set(key, "1", 15, TimeUnit.SECONDS);
            } else {
                redisTemplate.delete(key);
            }
        } catch (Exception e) {
            log.warn("Redis unavailable for setViewingDiscussion: {}", e.getMessage());
        }
    }

    public boolean isUserViewingDiscussion(String taskId, String userId) {
        String key = "task:viewer:" + taskId + ":" + userId;
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            return false;
        }
    }

    @Transactional
    public CommentEntity createComment(CommentEntity comment, String userId) {
        // Prevent JPA entity mass-assignment (id injection)
        comment.setId(null);
        if (comment.getContent() == null || comment.getContent().isBlank()) {
            throw new IllegalArgumentException("Nội dung bình luận không được để trống");
        }

        TaskEntity task = taskRepository.findById(comment.getTaskId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy công việc tương ứng để bình luận"));

        if (comment.getParentCommentId() != null) {
            CommentEntity parent = commentRepository.findById(comment.getParentCommentId())
                    .orElseThrow(() -> new IllegalArgumentException("Bình luận cha không tồn tại"));
            if (!parent.getTaskId().equals(comment.getTaskId())) {
                throw new IllegalArgumentException("Bình luận cha không thuộc cùng công việc");
            }
        }

        comment.setUserId(UUID.fromString(userId));
        comment.setCreatedAt(LocalDateTime.now());
        comment.setUpdatedAt(LocalDateTime.now());
        CommentEntity saved = commentRepository.save(comment);

        TaskLogEntity logEntry = new TaskLogEntity(
                null,
                saved.getTaskId(),
                UUID.fromString(userId),
                "ADD_COMMENT",
                null,
                "Đã thêm bình luận mới: " + (saved.getContent().length() > 50 ? saved.getContent().substring(0, 50) + "..." : saved.getContent()),
                LocalDateTime.now()
        );
        taskLogRepository.save(logEntry);

        try {
            Set<UUID> recipients = new HashSet<>();
            if (task.getAssigneeId() != null) recipients.add(task.getAssigneeId());
            if (task.getCreatorId() != null) recipients.add(task.getCreatorId());
            if (saved.getParentCommentId() != null) {
                commentRepository.findById(saved.getParentCommentId()).ifPresent(parent -> {
                    if (parent.getUserId() != null) recipients.add(parent.getUserId());
                });
            }
            List<CommentEntity> previousComments = commentRepository.findByTaskIdOrderByCreatedAtAsc(saved.getTaskId());
            for (CommentEntity c : previousComments) {
                if (c.getUserId() != null) recipients.add(c.getUserId());
            }

            for (UUID rId : recipients) {
                if (!rId.toString().equals(userId) && !isUserViewingDiscussion(task.getId().toString(), rId.toString())) {
                    String title = "Thảo luận mới trong công việc";
                    String content = "Có phản hồi mới trong cuộc thảo luận công việc \"" + task.getTitle() + "\"";
                    if (rId.equals(task.getAssigneeId())) {
                        title = "Bình luận mới trong công việc của bạn";
                        content = "Thành viên khác vừa bình luận vào công việc \"" + task.getTitle() + "\"";
                    } else if (rId.equals(task.getCreatorId())) {
                        title = "Bình luận mới trong công việc bạn tạo";
                        content = "Thành viên khác vừa bình luận vào công việc \"" + task.getTitle() + "\"";
                    }

                    notificationService.createNotificationWithNav(
                            rId.toString(),
                            title,
                            content,
                            "COMMENT",
                            null,
                            task.getProjectId(),
                            task.getId(),
                            saved.getId()
                    );
                }
            }
        } catch (Exception e) {
            log.warn("Failed to send comment notifications: {}", e.getMessage());
        }

        enrichComment(saved, task);
        saved.setContent(refreshAttachmentUrlInContent(saved.getContent()));

        broadcastProjectMessage(task.getProjectId().toString(), new TaskMessage(
                "ADD_COMMENT",
                saved.getTaskId().toString(),
                task.getProjectId().toString(),
                saved,
                userId
        ));

        return saved;
    }

    @Transactional(readOnly = true)
    public List<CommentEntity> getTaskComments(String taskId) {
        UUID taskUuid = UUID.fromString(taskId);
        List<CommentEntity> all = commentRepository.findByTaskIdOrderByCreatedAtAsc(taskUuid);
        if (all.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, CommentEntity> byId = new HashMap<>();
        for (CommentEntity c : all) {
            // Initialize likedUserIds within transaction
            c.getLikedUserIds().size();
            c.setContent(refreshAttachmentUrlInContent(c.getContent()));
            byId.put(c.getId(), c);
        }

        List<CommentEntity> roots = all.stream()
                .filter(c -> c.getParentCommentId() == null || !byId.containsKey(c.getParentCommentId()))
                .sorted((c1, c2) -> c2.getCreatedAt().compareTo(c1.getCreatedAt()))
                .toList();

        Set<UUID> rootIds = new HashSet<>();
        roots.forEach(r -> rootIds.add(r.getId()));

        List<CommentEntity> replies = all.stream()
                .filter(c -> c.getParentCommentId() != null && byId.containsKey(c.getParentCommentId()))
                .sorted(Comparator.comparing(CommentEntity::getCreatedAt))
                .toList();

        Map<UUID, List<CommentEntity>> repliesByRoot = new HashMap<>();
        List<CommentEntity> orphanedCyclic = new ArrayList<>();
        for (CommentEntity reply : replies) {
            UUID currParentId = reply.getParentCommentId();
            Set<UUID> visited = new HashSet<>();
            visited.add(reply.getId());
            while (currParentId != null && byId.containsKey(currParentId) && !rootIds.contains(currParentId)) {
                if (!visited.add(currParentId)) {
                    currParentId = null;
                    break;
                }
                currParentId = byId.get(currParentId).getParentCommentId();
            }
            if (currParentId != null && rootIds.contains(currParentId)) {
                repliesByRoot.computeIfAbsent(currParentId, k -> new ArrayList<>()).add(reply);
            } else {
                orphanedCyclic.add(reply);
            }
        }

        List<CommentEntity> sortedList = new ArrayList<>(all.size());
        for (CommentEntity root : roots) {
            sortedList.add(root);
            List<CommentEntity> threadReplies = repliesByRoot.get(root.getId());
            if (threadReplies != null) {
                sortedList.addAll(threadReplies);
            }
        }
        sortedList.addAll(orphanedCyclic);

        TaskEntity task = taskRepository.findById(taskUuid).orElse(null);
        enrichCommentsBatch(sortedList, task);

        return sortedList;
    }

    private void enrichCommentsBatch(List<CommentEntity> comments, TaskEntity task) {
        if (comments == null || comments.isEmpty()) return;

        Set<UUID> authorIds = new HashSet<>();
        for (CommentEntity c : comments) {
            if (c.getUserId() != null) authorIds.add(c.getUserId());
        }

        Map<UUID, UserEntity> usersById = new HashMap<>();
        for (UserEntity u : userRepository.findAllById(authorIds)) {
            usersById.put(u.getId(), u);
        }

        UUID wsId = null;
        if (task != null && task.getProjectId() != null) {
            wsId = projectRepository.findById(task.getProjectId())
                    .map(ProjectEntity::getWorkspaceId)
                    .orElse(null);
        }

        Map<UUID, WorkspaceMemberEntity> wsMembersByUser = new HashMap<>();
        Set<UUID> customRoleIds = new HashSet<>();
        if (wsId != null) {
            for (WorkspaceMemberEntity wm : workspaceMemberRepository.findByIdWorkspaceId(wsId)) {
                wsMembersByUser.put(wm.getId().getUserId(), wm);
                if (wm.getRoleId() != null) customRoleIds.add(wm.getRoleId());
            }
        }

        Map<UUID, String> customRoleNames = new HashMap<>();
        if (!customRoleIds.isEmpty()) {
            for (WorkspaceRoleEntity role : workspaceRoleRepository.findAllById(customRoleIds)) {
                customRoleNames.put(role.getId(), role.getName());
            }
        }

        // Batch-load project members (eliminates N+1 query inside loop)
        Map<UUID, ProjectMemberEntity> projMembersByUser = new HashMap<>();
        if (task != null && task.getProjectId() != null) {
            for (ProjectMemberEntity pm : projectMemberRepository.findByIdProjectId(task.getProjectId())) {
                projMembersByUser.put(pm.getId().getUserId(), pm);
            }
        }

        for (CommentEntity comment : comments) {
            UserEntity author = usersById.get(comment.getUserId());
            if (author != null) {
                comment.setAuthorName(author.getFullname());
                comment.setAuthorAvatarUrl(author.getAvatarUrl());
            }
            if (task != null) {
                WorkspaceMemberEntity wm = wsMembersByUser.get(comment.getUserId());
                if (wm != null) {
                    if (wm.getRoleId() != null && customRoleNames.containsKey(wm.getRoleId())) {
                        comment.setWorkspaceRole(customRoleNames.get(wm.getRoleId()));
                    } else {
                        comment.setWorkspaceRole(wm.getRole());
                    }
                }
                ProjectMemberEntity pm = projMembersByUser.get(comment.getUserId());
                if (pm != null) {
                    comment.setProjectRole(pm.getRole());
                }
                comment.setIsTaskAssignee(task.getAssigneeId() != null && task.getAssigneeId().equals(comment.getUserId()));
            }
        }
    }

    @Transactional
    public CommentEntity updateComment(String commentId, String newContent, String userId) {
        if (newContent == null || newContent.isBlank()) {
            throw new IllegalArgumentException("Nội dung bình luận không được để trống");
        }
        CommentEntity comment = commentRepository.findById(UUID.fromString(commentId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bình luận"));

        // Verify caller is still an active member of the project
        assertTaskAccess(comment.getTaskId(), userId, "MEMBER");

        if (!comment.getUserId().toString().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền chỉnh sửa bình luận này");
        }

        comment.setContent(newContent);
        comment.setUpdatedAt(LocalDateTime.now());
        CommentEntity saved = commentRepository.save(comment);
        saved.getLikedUserIds().size();

        TaskEntity task = taskRepository.findById(saved.getTaskId()).orElse(null);
        enrichComment(saved, task);
        if (task != null) {
            broadcastProjectMessage(task.getProjectId().toString(), new TaskMessage(
                    "UPDATE_COMMENT",
                    saved.getTaskId().toString(),
                    task.getProjectId().toString(),
                    saved,
                    userId
            ));
        }

        return saved;
    }

    @Transactional
    public void deleteComment(String commentId, String userId) {
        CommentEntity comment = commentRepository.findById(UUID.fromString(commentId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bình luận"));

        // Verify caller is still an active member of the project
        assertTaskAccess(comment.getTaskId(), userId, "VIEWER");

        TaskEntity task = taskRepository.findById(comment.getTaskId()).orElse(null);
        boolean isAuthor = comment.getUserId().toString().equals(userId);
        boolean isAdmin = false;

        if (!isAuthor && task != null && task.getProjectId() != null) {
            UUID userUuid = UUID.fromString(userId);
            isAdmin = projectMemberRepository.findById(new ProjectMemberId(task.getProjectId(), userUuid))
                    .map(pm -> "ADMIN".equalsIgnoreCase(pm.getRole()))
                    .orElse(false);

            if (!isAdmin) {
                isAdmin = projectRepository.findById(task.getProjectId())
                        .flatMap(proj -> workspaceMemberRepository.findById(new WorkspaceMemberId(proj.getWorkspaceId(), userUuid)))
                        .map(wm -> "ADMIN".equalsIgnoreCase(wm.getRole()))
                        .orElse(false);
            }
        }

        if (!isAuthor && !isAdmin) {
            throw new AccessDeniedException("Bạn không có quyền xóa bình luận này");
        }

        comment.getLikedUserIds().size();
        commentRepository.delete(comment);

        if (task != null) {
            broadcastProjectMessage(task.getProjectId().toString(), new TaskMessage(
                    "DELETE_COMMENT",
                    comment.getTaskId().toString(),
                    task.getProjectId().toString(),
                    comment,
                    userId
            ));
        }
    }

    @Transactional
    public CommentEntity toggleLike(String commentId, String userId) {
        CommentEntity comment = commentRepository.findById(UUID.fromString(commentId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bình luận"));

        assertTaskAccess(comment.getTaskId(), userId, "VIEWER");

        TaskEntity task = taskRepository.findById(comment.getTaskId()).orElse(null);
        UUID userUuid = UUID.fromString(userId);

        boolean isLikedNow = !comment.getLikedUserIds().contains(userUuid);
        if (comment.getLikedUserIds().contains(userUuid)) {
            comment.getLikedUserIds().remove(userUuid);
        } else {
            comment.getLikedUserIds().add(userUuid);
        }

        CommentEntity saved = commentRepository.save(comment);
        saved.getLikedUserIds().size();
        enrichComment(saved, task);

        if (task != null) {
            if (isLikedNow && saved.getUserId() != null && !saved.getUserId().toString().equals(userId)) {
                try {
                    if (!isUserViewingDiscussion(task.getId().toString(), saved.getUserId().toString())) {
                        notificationService.createNotificationWithNav(
                                saved.getUserId().toString(),
                                "Bình luận của bạn được thích",
                                "Thành viên khác vừa thích bình luận của bạn trong công việc \"" + task.getTitle() + "\"",
                                "COMMENT",
                                null,
                                task.getProjectId(),
                                task.getId(),
                                saved.getId()
                        );
                    }
                } catch (Exception e) {
                    log.warn("Failed to notify comment like: {}", e.getMessage());
                }
            }

            broadcastProjectMessage(task.getProjectId().toString(), new TaskMessage(
                    "LIKE_COMMENT",
                    saved.getTaskId().toString(),
                    task.getProjectId().toString(),
                    saved,
                    userId
            ));
        }

        return saved;
    }

    private void enrichComment(CommentEntity comment, TaskEntity task) {
        if (comment == null) return;

        userRepository.findById(comment.getUserId()).ifPresent(user -> {
            comment.setAuthorName(user.getFullname());
            comment.setAuthorAvatarUrl(user.getAvatarUrl());
        });

        if (task == null) {
            task = taskRepository.findById(comment.getTaskId()).orElse(null);
        }

        if (task != null) {
            if (task.getProjectId() != null) {
                projectRepository.findById(task.getProjectId()).ifPresent(proj -> {
                    UUID wsId = proj.getWorkspaceId();
                    if (wsId != null) {
                        workspaceMemberRepository.findById(new WorkspaceMemberId(wsId, comment.getUserId())).ifPresent(member -> {
                            if (member.getRoleId() != null) {
                                workspaceRoleRepository.findById(member.getRoleId()).ifPresent(r -> comment.setWorkspaceRole(r.getName()));
                            } else {
                                comment.setWorkspaceRole(member.getRole());
                            }
                        });
                    }
                });

                projectMemberRepository.findById(new ProjectMemberId(task.getProjectId(), comment.getUserId()))
                        .ifPresent(member -> comment.setProjectRole(member.getRole()));
            }

            comment.setIsTaskAssignee(task.getAssigneeId() != null && task.getAssigneeId().equals(comment.getUserId()));
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getCommentLikes(String commentId, String userId) {
        CommentEntity comment = commentRepository.findById(UUID.fromString(commentId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bình luận"));
        assertTaskAccess(comment.getTaskId(), userId, "VIEWER");
        if (comment.getLikedUserIds().isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (UserEntity u : userRepository.findAllById(comment.getLikedUserIds())) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", u.getId().toString());
            item.put("fullname", u.getFullname() != null ? u.getFullname() : "User");
            item.put("avatarUrl", u.getAvatarUrl() != null ? u.getAvatarUrl() : "");
            result.add(item);
        }
        return result;
    }
}
