package com.example.smartmanager.auth;

import com.example.smartmanager.workspaces.*;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.projects.ProjectMemberRepository;
import com.example.smartmanager.projects.ProjectMemberId;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.tasks.TaskEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import java.util.Optional;
import java.util.UUID;

@Service("securityService")
@RequiredArgsConstructor
public class SecurityService {

    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final WorkspaceRolePermissionRepository rolePermissionRepository;
    private final WorkspaceMemberPermissionRepository memberPermissionRepository;

    /**
     * Checks if a user has a specific granular permission in a workspace.
     * Verifies active workspace membership FIRST so removed members never retain orphaned overrides.
     */
    public boolean hasPermission(UUID workspaceId, UUID userId, String requiredPermission) {
        if (workspaceId == null || userId == null || requiredPermission == null) {
            return false;
        }

        // 1. Verify active workspace membership FIRST
        Optional<WorkspaceMemberEntity> memberOpt = workspaceMemberRepository.findById(
                new WorkspaceMemberId(workspaceId, userId)
        );
        if (memberOpt.isEmpty()) {
            return false;
        }

        WorkspaceMemberEntity member = memberOpt.get();

        // 2. Workspace ADMIN default bypass (cannot be locked out by overrides)
        if ("ADMIN".equalsIgnoreCase(member.getRole())) {
            return true;
        }

        // 3. Check direct member permission overrides
        Optional<WorkspaceMemberPermissionEntity> overrideOpt = memberPermissionRepository.findById(
                new WorkspaceMemberPermissionId(workspaceId, userId, requiredPermission)
        );
        if (overrideOpt.isPresent()) {
            return overrideOpt.get().isAllowed();
        }

        // 4. Custom role check
        if (member.getRoleId() != null) {
            Optional<WorkspaceRolePermissionEntity> rolePermOpt = rolePermissionRepository.findById(
                    new WorkspaceRolePermissionId(member.getRoleId(), requiredPermission)
            );
            return rolePermOpt.isPresent();
        }

        // 5. Default roles fallback mapping
        String userRole = member.getRole();
        if ("MEMBER".equalsIgnoreCase(userRole)) {
            return !"WORKSPACE_UPDATE".equals(requiredPermission) &&
                   !"WORKSPACE_DELETE".equals(requiredPermission) &&
                   !"WORKSPACE_ROLE_MANAGE".equals(requiredPermission) &&
                   !"WORKSPACE_MEMBER_REMOVE".equals(requiredPermission) &&
                   !"PROJECT_DELETE".equals(requiredPermission);
        }

        if ("VIEWER".equalsIgnoreCase(userRole)) {
            return "WORKSPACE_VIEW".equals(requiredPermission) ||
                   "PROJECT_VIEW".equals(requiredPermission) ||
                   "TASK_VIEW".equals(requiredPermission);
        }

        return false;
    }

    /**
     * Checks a specific granular workspace permission for the currently authenticated user.
     */
    public boolean hasWorkspacePermission(String workspaceId, String requiredPermission) {
        try {
            if (workspaceId == null || requiredPermission == null) {
                return false;
            }
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()
                    || !(authentication.getPrincipal() instanceof UserPrincipal userPrincipal)) {
                return false;
            }
            return hasPermission(UUID.fromString(workspaceId), UUID.fromString(userPrincipal.getId()), requiredPermission);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Checks workspace role constraints mapped to permissions.
     */
    public boolean hasWorkspaceRole(String workspaceId, String requiredRole) {
        try {
            if (workspaceId == null || requiredRole == null) {
                return false;
            }
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()) {
                return false;
            }

            Object principal = authentication.getPrincipal();
            if (!(principal instanceof UserPrincipal userPrincipal)) {
                return false;
            }

            UUID uId = UUID.fromString(userPrincipal.getId());
            UUID wsId = UUID.fromString(workspaceId);

            if ("ADMIN".equalsIgnoreCase(requiredRole)) {
                return hasPermission(wsId, uId, "WORKSPACE_ROLE_MANAGE") ||
                       hasPermission(wsId, uId, "WORKSPACE_UPDATE");
            }
            if ("MEMBER".equalsIgnoreCase(requiredRole)) {
                return hasPermission(wsId, uId, "PROJECT_CREATE") ||
                       hasPermission(wsId, uId, "TASK_CREATE") ||
                       hasPermission(wsId, uId, "WORKSPACE_MEMBER_INVITE");
            }
            return hasPermission(wsId, uId, "WORKSPACE_VIEW");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Checks project role constraints for a specific userId (used by REST @PreAuthorize and WebSocket STOMP).
     */
    public boolean hasProjectRoleForUser(UUID projId, UUID userId, String requiredRole) {
        if (projId == null || userId == null || requiredRole == null) {
            return false;
        }
        Optional<ProjectEntity> projectOpt = projectRepository.findById(projId);
        if (projectOpt.isEmpty()) {
            return false;
        }
        UUID wsId = projectOpt.get().getWorkspaceId();

        // Must be a member of the parent workspace
        Optional<WorkspaceMemberEntity> wsMemberOpt = workspaceMemberRepository.findById(
                new WorkspaceMemberId(wsId, userId)
        );
        if (wsMemberOpt.isEmpty()) {
            return false;
        }

        WorkspaceMemberEntity wsMember = wsMemberOpt.get();

        // 1. Workspace ADMIN always has full project permissions
        if ("ADMIN".equalsIgnoreCase(wsMember.getRole())) {
            return true;
        }

        // 2. Project-level membership takes precedence
        Optional<com.example.smartmanager.projects.ProjectMemberEntity> pmOpt = projectMemberRepository.findById(
                new com.example.smartmanager.projects.ProjectMemberId(projId, userId)
        );
        if (pmOpt.isPresent()) {
            String pmRole = pmOpt.get().getRole();

            if (!hasPermission(wsId, userId, "PROJECT_VIEW")) {
                return false;
            }

            if ("ADMIN".equalsIgnoreCase(pmRole)) {
                return true;
            }
            if ("MEMBER".equalsIgnoreCase(pmRole)) {
                if ("ADMIN".equalsIgnoreCase(requiredRole)) {
                    return false;
                }
                if ("MEMBER".equalsIgnoreCase(requiredRole)) {
                    return hasPermission(wsId, userId, "TASK_UPDATE") || hasPermission(wsId, userId, "TASK_CREATE");
                }
                return "VIEWER".equalsIgnoreCase(requiredRole);
            }
            // pmRole is VIEWER
            return "VIEWER".equalsIgnoreCase(requiredRole);
        }

        // 3. Not explicitly in project_members:
        // Workspace VIEWER (single-project guests) MUST NOT access other projects in the workspace!
        if ("VIEWER".equalsIgnoreCase(wsMember.getRole())) {
            return false;
        }

        // Workspace MEMBER / custom role fallback (never grants implicit Project ADMIN unless explicitly granted PROJECT_DELETE/WORKSPACE_ROLE_MANAGE)
        if ("ADMIN".equalsIgnoreCase(requiredRole)) {
            return hasPermission(wsId, userId, "PROJECT_DELETE") || hasPermission(wsId, userId, "WORKSPACE_ROLE_MANAGE");
        } else if ("MEMBER".equalsIgnoreCase(requiredRole)) {
            return hasPermission(wsId, userId, "TASK_CREATE") || hasPermission(wsId, userId, "TASK_UPDATE");
        } else {
            return hasPermission(wsId, userId, "PROJECT_VIEW");
        }
    }

    /**
     * Checks project role constraints mapped to permissions for the authenticated principal.
     */
    public boolean hasProjectRole(String projectId, String requiredRole) {
        try {
            if (projectId == null || requiredRole == null) {
                return false;
            }
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal userPrincipal) {
                return hasProjectRoleForUser(UUID.fromString(projectId), UUID.fromString(userPrincipal.getId()), requiredRole);
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Checks task role constraints mapped to permissions.
     */
    public boolean hasTaskRole(String taskId, String requiredRole) {
        try {
            if (taskId == null || requiredRole == null) {
                return false;
            }
            UUID tId = UUID.fromString(taskId);
            Optional<TaskEntity> taskOpt = taskRepository.findById(tId);
            if (taskOpt.isEmpty()) {
                return false;
            }
            return hasProjectRole(taskOpt.get().getProjectId().toString(), requiredRole);
        } catch (Exception e) {
            return false;
        }
    }
}
