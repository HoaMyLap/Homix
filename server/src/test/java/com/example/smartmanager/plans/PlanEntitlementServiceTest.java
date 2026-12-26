package com.example.smartmanager.plans;

import com.example.smartmanager.projects.ProjectFileRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskFileRepository;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceEntity;
import com.example.smartmanager.workspaces.WorkspaceFileRepository;
import com.example.smartmanager.workspaces.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlanEntitlementServiceTest {

    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private ProjectRepository projectRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private UserRepository userRepository;
    @Mock private WorkspaceFileRepository workspaceFileRepository;
    @Mock private ProjectFileRepository projectFileRepository;
    @Mock private TaskFileRepository taskFileRepository;

    @InjectMocks
    private PlanEntitlementService service;

    private UUID wsId;
    private UUID ownerId;
    private WorkspaceEntity workspace;

    @BeforeEach
    void setUp() {
        wsId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        workspace = new WorkspaceEntity();
        workspace.setId(wsId);
        workspace.setOwnerId(ownerId);
    }

    private UserEntity makeUser(String role, String plan) {
        UserEntity u = new UserEntity();
        u.setId(ownerId);
        u.setSystemRole(role);
        u.setSubscriptionPlan(plan);
        return u;
    }

    @Test
    void freePlanBlocksAiAndCustomRbac() {
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace));
        when(userRepository.findById(ownerId)).thenReturn(Optional.of(makeUser("USER", "FREE")));

        PlanUpgradeRequiredException aiEx = assertThrows(
                PlanUpgradeRequiredException.class,
                () -> service.requireAiAccessAndConsumeQuota(wsId, "AI_SUBTASKS")
        );
        assertEquals("PRO", aiEx.getRequiredPlan());
        assertEquals("AI_SUBTASKS", aiEx.getFeature());

        PlanUpgradeRequiredException rbacEx = assertThrows(
                PlanUpgradeRequiredException.class,
                () -> service.requireCustomRbacAccess(wsId)
        );
        assertEquals("ENTERPRISE", rbacEx.getRequiredPlan());
        assertEquals("CUSTOM_RBAC", rbacEx.getFeature());
    }

    @Test
    void proPlanAllowsAiButBlocksCustomRbac() {
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace));
        when(userRepository.findById(ownerId)).thenReturn(Optional.of(makeUser("USER", "PRO")));

        assertDoesNotThrow(() -> service.requireAiAccessAndConsumeQuota(wsId, "AI_REPORT"));

        PlanUpgradeRequiredException rbacEx = assertThrows(
                PlanUpgradeRequiredException.class,
                () -> service.requireCustomRbacAccess(wsId)
        );
        assertEquals("ENTERPRISE", rbacEx.getRequiredPlan());
    }

    @Test
    void enterprisePlanAllowsAllFeatures() {
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace));
        when(userRepository.findById(ownerId)).thenReturn(Optional.of(makeUser("USER", "ENTERPRISE")));

        assertDoesNotThrow(() -> service.requireAiAccessAndConsumeQuota(wsId, "AI_SMART_SEARCH"));
        assertDoesNotThrow(() -> service.requireCustomRbacAccess(wsId));
    }

    @Test
    void storageQuotaEnforcedForFreePlan() {
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace));
        when(userRepository.findById(ownerId)).thenReturn(Optional.of(makeUser("USER", "FREE")));
        when(workspaceFileRepository.sumSizeByWorkspaceOwnerId(ownerId)).thenReturn(490L * 1024L * 1024L);
        when(projectFileRepository.sumSizeByWorkspaceOwnerId(ownerId)).thenReturn(5L * 1024L * 1024L);
        when(taskFileRepository.sumSizeByWorkspaceOwnerId(ownerId)).thenReturn(0L);

        assertDoesNotThrow(() -> service.requireStorageQuotaForWorkspace(wsId, 5L * 1024L * 1024L));

        PlanUpgradeRequiredException ex = assertThrows(
                PlanUpgradeRequiredException.class,
                () -> service.requireStorageQuotaForWorkspace(wsId, 10L * 1024L * 1024L)
        );
        assertEquals("PRO", ex.getRequiredPlan());
        assertEquals("STORAGE_QUOTA", ex.getFeature());
    }
}
