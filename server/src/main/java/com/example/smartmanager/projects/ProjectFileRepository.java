package com.example.smartmanager.projects;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.UUID;

@Repository
public interface ProjectFileRepository extends JpaRepository<ProjectFileEntity, UUID> {
    List<ProjectFileEntity> findByProjectIdOrderByUploadedAtDesc(UUID projectId);
    List<ProjectFileEntity> findByProjectIdInOrderByUploadedAtDesc(java.util.Collection<UUID> projectIds);
    List<ProjectFileEntity> findByProjectIdAndFolderIdOrderByUploadedAtDesc(UUID projectId, UUID folderId);
    List<ProjectFileEntity> findByProjectIdAndFolderIdIsNullOrderByUploadedAtDesc(UUID projectId);
    List<ProjectFileEntity> findByFolderId(UUID folderId);
    void deleteByFolderId(UUID folderId);
    List<ProjectFileEntity> findByUrlContaining(String objectKey);

    @Query("SELECT COALESCE(SUM(f.size), 0) FROM ProjectFileEntity f WHERE f.projectId IN " +
           "(SELECT p.id FROM ProjectEntity p WHERE p.workspaceId IN " +
           "(SELECT w.id FROM WorkspaceEntity w WHERE w.ownerId = :ownerId))")
    Long sumSizeByWorkspaceOwnerId(@Param("ownerId") UUID ownerId);
}
