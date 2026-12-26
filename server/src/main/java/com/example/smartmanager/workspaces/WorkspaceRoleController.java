package com.example.smartmanager.workspaces;

import com.example.smartmanager.plans.PlanEntitlementService;
import lombok.RequiredArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}")
@RequiredArgsConstructor
@Slf4j
public class WorkspaceRoleController {

    private static final Set<String> VALID_BASE_ROLES = Set.of("ADMIN", "MEMBER", "VIEWER");

    private final WorkspaceRoleRepository roleRepository;
    private final WorkspaceRolePermissionRepository rolePermissionRepository;
    private final WorkspaceMemberPermissionRepository memberPermissionRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final com.example.smartmanager.projects.ProjectRepository projectRepository;
    private final com.example.smartmanager.projects.ProjectMemberRepository projectMemberRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final PlanEntitlementService planEntitlementService;

    @Data
    @NoArgsConstructor
    public static class CreateRoleRequest {
        private String name;
        private String description;
        private List<String> permissions;
    }

    @Data
    @NoArgsConstructor
    public static class UpdateMemberRoleRequest {
        private String role;
        private String roleId; // UUID as string, or null
    }

    @Data
    @NoArgsConstructor
    public static class PermissionOverrideDto {
        private String permission;
        private boolean isAllowed;
    }

    @GetMapping("/roles")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'VIEWER')")
    public ResponseEntity<?> getWorkspaceRoles(@PathVariable("workspaceId") String workspaceId) {
        UUID wsId = UUID.fromString(workspaceId);
        List<WorkspaceRoleEntity> roles = roleRepository.findByWorkspaceId(wsId);
        List<UUID> roleIds = roles.stream().map(WorkspaceRoleEntity::getId).collect(Collectors.toList());

        Map<UUID, List<String>> permsByRole = roleIds.isEmpty()
                ? Collections.emptyMap()
                : rolePermissionRepository.findByIdRoleIdIn(roleIds).stream()
                        .collect(Collectors.groupingBy(
                                p -> p.getId().getRoleId(),
                                Collectors.mapping(p -> p.getId().getPermission(), Collectors.toList())
                        ));

        List<Map<String, Object>> response = roles.stream().map(role -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", role.getId().toString());
            map.put("workspaceId", role.getWorkspaceId().toString());
            map.put("name", role.getName());
            map.put("description", role.getDescription());
            map.put("createdAt", role.getCreatedAt());
            map.put("permissions", permsByRole.getOrDefault(role.getId(), Collections.emptyList()));
            return map;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/roles")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN')")
    @Transactional
    public ResponseEntity<?> createRole(
            @PathVariable("workspaceId") String workspaceId,
            @RequestBody CreateRoleRequest req) {
        if (req.getName() == null || req.getName().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Tên vai trò không được để trống"));
        }

        UUID wsId = UUID.fromString(workspaceId);
        planEntitlementService.requireCustomRbacAccess(wsId);
        WorkspaceRoleEntity role = new WorkspaceRoleEntity();
        role.setWorkspaceId(wsId);
        role.setName(req.getName().trim());
        role.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        role.setCreatedAt(java.time.LocalDateTime.now());
        WorkspaceRoleEntity savedRole = roleRepository.save(role);

        if (req.getPermissions() != null) {
            for (String p : req.getPermissions()) {
                if (p != null && !p.isBlank()) {
                    WorkspaceRolePermissionId id = new WorkspaceRolePermissionId(savedRole.getId(), p.trim());
                    rolePermissionRepository.save(new WorkspaceRolePermissionEntity(id));
                }
            }
        }

        return ResponseEntity.ok(savedRole);
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN')")
    @Transactional
    public ResponseEntity<?> updateRole(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("roleId") String roleId,
            @RequestBody CreateRoleRequest req) {
        UUID rId = UUID.fromString(roleId);
        planEntitlementService.requireCustomRbacAccess(UUID.fromString(workspaceId));
        WorkspaceRoleEntity role = roleRepository.findById(rId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy vai trò"));
        if (!role.getWorkspaceId().toString().equals(workspaceId)) {
            throw new IllegalArgumentException("Vai trò không thuộc Workspace này");
        }

        if (req.getName() == null || req.getName().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Tên vai trò không được để trống"));
        }

        role.setName(req.getName().trim());
        role.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        roleRepository.save(role);

        // Refresh permissions (flush delete before re-inserting composite PKs)
        rolePermissionRepository.deleteByIdRoleId(rId);
        rolePermissionRepository.flush();
        if (req.getPermissions() != null) {
            Set<String> uniquePerms = new LinkedHashSet<>();
            for (String p : req.getPermissions()) {
                if (p != null && !p.isBlank()) {
                    uniquePerms.add(p.trim());
                }
            }
            for (String p : uniquePerms) {
                WorkspaceRolePermissionId id = new WorkspaceRolePermissionId(role.getId(), p);
                rolePermissionRepository.save(new WorkspaceRolePermissionEntity(id));
            }
        }

        return ResponseEntity.ok(role);
    }

    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN')")
    @Transactional
    public ResponseEntity<?> deleteRole(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("roleId") String roleId) {
        UUID rId = UUID.fromString(roleId);
        planEntitlementService.requireCustomRbacAccess(UUID.fromString(workspaceId));
        WorkspaceRoleEntity role = roleRepository.findById(rId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy vai trò"));
        if (!role.getWorkspaceId().toString().equals(workspaceId)) {
            throw new IllegalArgumentException("Vai trò không thuộc Workspace này");
        }
        
        // Remove mappings in workspace_members
        List<WorkspaceMemberEntity> members = workspaceMemberRepository.findByIdWorkspaceId(UUID.fromString(workspaceId));
        for (WorkspaceMemberEntity m : members) {
            if (rId.equals(m.getRoleId())) {
                m.setRoleId(null);
                workspaceMemberRepository.save(m);
            }
        }

        rolePermissionRepository.deleteByIdRoleId(rId);
        roleRepository.deleteById(rId);
        return ResponseEntity.ok(Map.of("message", "Xóa vai trò thành công"));
    }

    @GetMapping("/members/{userId}/permissions")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN') or #userId == principal.id")
    public ResponseEntity<?> getMemberPermissions(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("userId") String userId) {
        UUID wsId = UUID.fromString(workspaceId);
        UUID uId = UUID.fromString(userId);

        List<WorkspaceMemberPermissionEntity> overrides = memberPermissionRepository.findByIdWorkspaceIdAndIdUserId(wsId, uId);
        List<PermissionOverrideDto> response = overrides.stream().map(o -> {
            PermissionOverrideDto dto = new PermissionOverrideDto();
            dto.setPermission(o.getId().getPermission());
            dto.setAllowed(o.isAllowed());
            return dto;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/members/{userId}/permissions")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN')")
    @Transactional
    public ResponseEntity<?> saveMemberPermissions(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("userId") String userId,
            @RequestBody List<PermissionOverrideDto> req) {
        UUID wsId = UUID.fromString(workspaceId);
        UUID uId = UUID.fromString(userId);
        planEntitlementService.requireCustomRbacAccess(wsId);

        WorkspaceEntity ws = workspaceRepository.findById(wsId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy không gian làm việc"));
        if (ws.getOwnerId() != null && ws.getOwnerId().equals(uId)) {
            throw new IllegalArgumentException("Không thể chỉnh sửa giới hạn quyền của Chủ sở hữu (Owner) không gian làm việc");
        }
        if (!workspaceMemberRepository.existsById(new WorkspaceMemberId(wsId, uId))) {
            throw new IllegalArgumentException("Người dùng không phải là thành viên của Workspace này");
        }

        memberPermissionRepository.deleteByIdWorkspaceIdAndIdUserId(wsId, uId);
        memberPermissionRepository.flush();
        if (req != null) {
            Map<String, Boolean> uniqueOverrides = new LinkedHashMap<>();
            for (PermissionOverrideDto dto : req) {
                if (dto.getPermission() != null && !dto.getPermission().isBlank()) {
                    uniqueOverrides.put(dto.getPermission().trim(), dto.isAllowed());
                }
            }
            for (Map.Entry<String, Boolean> entry : uniqueOverrides.entrySet()) {
                WorkspaceMemberPermissionId id = new WorkspaceMemberPermissionId(wsId, uId, entry.getKey());
                memberPermissionRepository.save(new WorkspaceMemberPermissionEntity(id, entry.getValue()));
            }
        }

        return ResponseEntity.ok(Map.of("message", "Lưu quyền thành viên thành công"));
    }

    @PutMapping("/members/{userId}/role")
    @PreAuthorize("@securityService.hasWorkspaceRole(#workspaceId, 'ADMIN')")
    @Transactional
    public ResponseEntity<?> updateMemberRole(
            @PathVariable("workspaceId") String workspaceId,
            @PathVariable("userId") String userId,
            @RequestBody UpdateMemberRoleRequest req) {
        UUID wsId = UUID.fromString(workspaceId);
        UUID uId = UUID.fromString(userId);

        String normalizedRole = null;
        if (req.getRole() != null && !req.getRole().isBlank()) {
            normalizedRole = req.getRole().trim().toUpperCase(Locale.ROOT);
            if (!VALID_BASE_ROLES.contains(normalizedRole)) {
                throw new IllegalArgumentException("Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, MEMBER hoặc VIEWER.");
            }
        }

        WorkspaceEntity ws = workspaceRepository.findById(wsId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy không gian làm việc"));
        if (ws.getOwnerId() != null && ws.getOwnerId().equals(uId)) {
            boolean isDemoted = (normalizedRole != null && !"ADMIN".equals(normalizedRole))
                    || (req.getRoleId() != null && !req.getRoleId().isBlank());
            if (isDemoted) {
                throw new IllegalArgumentException("Không thể hạ quyền của Chủ sở hữu (Owner) không gian làm việc");
            }
        }

        WorkspaceMemberEntity member = workspaceMemberRepository.findById(new WorkspaceMemberId(wsId, uId))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thành viên trong Workspace"));

        if (normalizedRole != null) {
            member.setRole(normalizedRole);
        }

        String customRoleName = null;
        String customRoleIdStr = null;
        if (req.getRoleId() != null && !req.getRoleId().isBlank()) {
            UUID customRoleId = UUID.fromString(req.getRoleId().trim());
            if (!customRoleId.equals(member.getRoleId())) {
                planEntitlementService.requireCustomRbacAccess(wsId);
            }
            WorkspaceRoleEntity customRole = roleRepository.findById(customRoleId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy vai trò tùy chỉnh"));
            if (!customRole.getWorkspaceId().equals(wsId)) {
                throw new IllegalArgumentException("Vai trò tùy chỉnh không thuộc Workspace này");
            }
            member.setRoleId(customRoleId);
            customRoleIdStr = customRoleId.toString();
            customRoleName = customRole.getName();
        } else {
            member.setRoleId(null);
        }

        workspaceMemberRepository.save(member);

        List<com.example.smartmanager.projects.ProjectEntity> projects = projectRepository.findByWorkspaceId(wsId);
        if (normalizedRole != null) {
            final String newBaseRole = normalizedRole;
            for (com.example.smartmanager.projects.ProjectEntity p : projects) {
                projectMemberRepository.findById(new com.example.smartmanager.projects.ProjectMemberId(p.getId(), uId))
                        .ifPresent(pm -> {
                            pm.setRole(newBaseRole);
                            projectMemberRepository.save(pm);
                        });
            }
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("userId", userId);
        payload.put("role", member.getRole());
        payload.put("roleId", customRoleIdStr);
        payload.put("customRoleName", customRoleName);

        List<String> projectIds = projects.stream().map(p -> p.getId().toString()).toList();
        Runnable broadcast = () -> {
            try {
                Map<String, Object> wsMsg = new HashMap<>();
                wsMsg.put("action", "UPDATE_MEMBER");
                wsMsg.put("workspaceId", workspaceId);
                wsMsg.put("payload", payload);
                messagingTemplate.convertAndSend("/topic/workspaces/" + workspaceId, wsMsg);

                for (String pId : projectIds) {
                    Map<String, Object> pMsg = new HashMap<>();
                    pMsg.put("action", "UPDATE_MEMBER");
                    pMsg.put("projectId", pId);
                    pMsg.put("payload", payload);
                    messagingTemplate.convertAndSend("/topic/projects/" + pId, pMsg);
                }
            } catch (Exception e) {
                log.warn("Failed to broadcast UPDATE_MEMBER: {}", e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcast.run();
                }
            });
        } else {
            broadcast.run();
        }

        return ResponseEntity.ok(Map.of("message", "Cập nhật vai trò thành công"));
    }
}
