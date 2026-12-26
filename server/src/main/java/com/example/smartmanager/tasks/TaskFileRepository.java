package com.example.smartmanager.tasks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.UUID;

@Repository
public interface TaskFileRepository extends JpaRepository<TaskFileEntity, UUID> {
    List<TaskFileEntity> findByTaskIdOrderByUploadedAtDesc(UUID taskId);
    List<TaskFileEntity> findByTaskIdInOrderByUploadedAtDesc(java.util.Collection<UUID> taskIds);
    List<TaskFileEntity> findByUrlContaining(String objectKey);

    @Query("SELECT COALESCE(SUM(f.size), 0) FROM TaskFileEntity f WHERE f.taskId IN " +
           "(SELECT t.id FROM TaskEntity t WHERE t.projectId IN " +
           "(SELECT p.id FROM ProjectEntity p WHERE p.workspaceId IN " +
           "(SELECT w.id FROM WorkspaceEntity w WHERE w.ownerId = :ownerId)))")
    Long sumSizeByWorkspaceOwnerId(@Param("ownerId") UUID ownerId);
}
