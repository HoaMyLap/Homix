package com.example.smartmanager.tasks.schedulers;

import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class PositionReindexScheduler {

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final TransactionTemplate transactionTemplate;

    /**
     * Tự động quét và re-index vị trí thẻ công việc định kỳ mỗi 10 phút
     * Tách transaction riêng cho từng dự án và chỉ broadcast sau khi commit thành công.
     */
    @Scheduled(fixedRate = 600000)
    public void reindexTaskPositions() {
        List<ProjectEntity> projects = projectRepository.findAll();
        String[] statuses = {"TODO", "IN_PROGRESS", "DONE"};
        int reindexedProjects = 0;

        for (ProjectEntity project : projects) {
            try {
                Boolean projectModified = transactionTemplate.execute(txStatus -> {
                    boolean modified = false;
                    for (String status : statuses) {
                        List<TaskEntity> tasks = taskRepository
                                .findByProjectIdAndParentTaskIdIsNullAndStatusOrderByPositionAsc(project.getId(), status);
                        if (tasks.size() < 2) continue;

                        boolean needsReindex = false;
                        for (int i = 0; i < tasks.size() - 1; i++) {
                            double diff = tasks.get(i + 1).getPosition() - tasks.get(i).getPosition();
                            if (diff < 1e-6) {
                                needsReindex = true;
                                break;
                            }
                        }

                        if (needsReindex) {
                            log.info("Phát hiện tiệm cận số thực tại Project: {} - Cột: {}. Đang giãn cách lại vị trí...", project.getName(), status);
                            double newPos = 1000.0;
                            for (TaskEntity task : tasks) {
                                task.setPosition(newPos);
                                taskRepository.save(task);
                                newPos += 1000.0;
                            }
                            modified = true;
                        }
                    }
                    return modified;
                });

                if (Boolean.TRUE.equals(projectModified)) {
                    reindexedProjects++;
                    try {
                        messagingTemplate.convertAndSend(
                                "/topic/projects/" + project.getId(),
                                Map.of(
                                        "action", "REINDEX_POSITIONS",
                                        "projectId", project.getId().toString()
                                )
                        );
                    } catch (Exception e) {
                        log.warn("Không thể phát thông báo WebSocket REINDEX_POSITIONS cho project {}: {}", project.getId(), e.getMessage());
                    }
                }
            } catch (Exception e) {
                log.warn("Bỏ qua re-index project {} do xung đột cập nhật đồng thời: {}", project.getId(), e.getMessage());
            }
        }
        if (reindexedProjects > 0) {
            log.info("Hoàn tất tiến trình re-index vị trí. Đã chuẩn hóa lại {} dự án.", reindexedProjects);
        }
    }
}
