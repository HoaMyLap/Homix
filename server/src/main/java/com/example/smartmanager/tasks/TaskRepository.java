package com.example.smartmanager.tasks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TaskRepository extends JpaRepository<TaskEntity, UUID> {

    List<TaskEntity> findByProjectId(UUID projectId);

    List<TaskEntity> findByProjectIdAndStatusOrderByPositionAsc(UUID projectId, String status);

    List<TaskEntity> findByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionAsc(UUID projectId, String status);

    List<TaskEntity> findByParentTaskId(UUID parentTaskId);

    List<TaskEntity> findByParentTaskIdOrderByPositionAsc(UUID parentTaskId);

    Optional<TaskEntity> findFirstByProjectIdAndStatusOrderByPositionDesc(UUID projectId, String status);

    Optional<TaskEntity> findFirstByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionDesc(UUID projectId, String status);

    Optional<TaskEntity> findFirstByParentTaskIdOrderByPositionDesc(UUID parentTaskId);

    List<TaskEntity> findByStatusNotAndDueDateIsNotNullAndDueDateBeforeAndRemindedFalse(String status, LocalDateTime dueDate);

    List<TaskEntity> findByStatusNotAndDueDateBetweenAndRemindedFalse(
            String status,
            LocalDateTime startDate,
            LocalDateTime endDate
    );

    List<TaskEntity> findByStatusNotAndAssigneeIdIsNotNullAndDueDateBetweenAndRemindedFalse(
            String status,
            LocalDateTime startDate,
            LocalDateTime endDate
    );
}
