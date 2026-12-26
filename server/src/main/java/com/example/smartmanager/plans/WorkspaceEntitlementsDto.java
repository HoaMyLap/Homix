package com.example.smartmanager.plans;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkspaceEntitlementsDto {
    private String workspaceId;
    private String ownerId;
    private String plan; // Effective plan: FREE, PRO, ENTERPRISE

    private int maxWorkspaces; // -1 = unlimited
    private int maxProjectsPerWorkspace; // -1 = unlimited

    private boolean canUseAi;
    private int aiDailyLimit; // 0 = blocked, -1 = unlimited
    private long aiDailyUsed;
    private long aiDailyRemaining; // -1 = unlimited

    private boolean canUseExcelAndPdf;
    private boolean canUseCustomRbac;

    private long storageLimitBytes;
    private long storageUsedBytes;
}
