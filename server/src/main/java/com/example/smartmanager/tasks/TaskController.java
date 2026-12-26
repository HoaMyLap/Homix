package com.example.smartmanager.tasks;

import com.example.smartmanager.ai.AiJob;
import com.example.smartmanager.ai.AiWorker;
import com.example.smartmanager.auth.UserPrincipal;
import com.example.smartmanager.plans.PlanEntitlementService;
import com.example.smartmanager.plans.PlanQuotaExceededException;
import com.example.smartmanager.plans.PlanUpgradeRequiredException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final StringRedisTemplate redisTemplate;
    private final PlanEntitlementService planEntitlementService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostMapping
    @PreAuthorize("#task.projectId != null and @securityService.hasProjectRole(#task.projectId.toString(), 'MEMBER')")
    public ResponseEntity<?> createTask(
            @Valid @RequestBody TaskEntity task,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            TaskEntity created = taskService.createTask(task, userPrincipal.getId());
            return ResponseEntity.ok(created);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/batch")
    @PreAuthorize("@securityService.hasProjectRole(#request.projectId, 'MEMBER')")
    public ResponseEntity<?> createBatchTasks(
            @RequestBody BatchCreateTasksRequest request,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            List<TaskEntity> created = taskService.createBatchTasks(request, userPrincipal.getId());
            return ResponseEntity.ok(created);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/project/{projectId}")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<List<TaskEntity>> getProjectTasks(@PathVariable("projectId") String projectId) {
        List<TaskEntity> tasks = taskService.getProjectTasks(projectId);
        return ResponseEntity.ok(tasks);
    }

    @GetMapping("/project/{projectId}/status/{status}")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<List<TaskEntity>> getTasksByStatus(
            @PathVariable("projectId") String projectId,
            @PathVariable("status") String status) {
        List<TaskEntity> tasks = taskService.getTasksByStatus(projectId, status);
        return ResponseEntity.ok(tasks);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'VIEWER')")
    public ResponseEntity<?> getTaskById(@PathVariable("id") String taskId) {
        try {
            TaskEntity task = taskService.getTaskById(taskId);
            return ResponseEntity.ok(task);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}/subtasks")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'VIEWER')")
    public ResponseEntity<List<TaskEntity>> getSubtasks(@PathVariable("id") String taskId) {
        List<TaskEntity> subtasks = taskService.getSubtasks(taskId);
        return ResponseEntity.ok(subtasks);
    }

    @PutMapping
    @PreAuthorize("#task.id != null and @securityService.hasTaskRole(#task.id.toString(), 'MEMBER')")
    public ResponseEntity<?> updateTask(
            @Valid @RequestBody TaskEntity task,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        TaskEntity updated = taskService.updateTask(task, userPrincipal.getId());
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> deleteTask(
            @PathVariable("id") String taskId,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            taskService.deleteTask(taskId, userPrincipal.getId());
            return ResponseEntity.ok(Map.of("message", "Xóa công việc thành công"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PatchMapping("/{id}/move")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> moveTask(
            @PathVariable("id") String taskId,
            @Valid @RequestBody MoveTaskRequest request,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            TaskEntity moved = taskService.moveTask(
                    taskId,
                    request.getNewStatus(),
                    request.getPrevPosition(),
                    request.getNextPosition(),
                    userPrincipal.getId()
            );
            return ResponseEntity.ok(moved);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/ai-subtasks")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> generateAiSubtasks(
            @PathVariable("id") String taskId,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            TaskEntity task = taskService.getTaskById(taskId);
            planEntitlementService.requireAiAccessForProjectAndConsumeQuota(task.getProjectId(), "AI_SUBTASKS");
            AiJob job = new AiJob(
                    task.getId().toString(),
                    task.getTitle(),
                    task.getDescription(),
                    task.getProjectId().toString(),
                    userPrincipal.getId()
            );
            String payload = objectMapper.writeValueAsString(job);
            redisTemplate.opsForList().leftPush(AiWorker.AI_SUBTASKS_QUEUE, payload);
            return ResponseEntity.accepted().body(Map.of(
                    "message", "Công việc phân rã đã được đưa vào hàng đợi AI",
                    "status", "QUEUED",
                    "taskId", taskId
            ));
        } catch (PlanUpgradeRequiredException | PlanQuotaExceededException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/suggest-subtasks")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> suggestAiSubtasks(@PathVariable("id") String taskId) {
        try {
            planEntitlementService.requireAiAccessForTaskAndConsumeQuota(UUID.fromString(taskId), "AI_SUBTASKS");
            List<String> suggestions = taskService.suggestAiSubtasks(taskId);
            return ResponseEntity.ok(Map.of("suggestions", suggestions));
        } catch (PlanUpgradeRequiredException | PlanQuotaExceededException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/batch-subtasks")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> addBatchSubtasks(
            @PathVariable("id") String taskId,
            @RequestBody Map<String, List<String>> body,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            List<String> subtasks = body.get("subtasks");
            List<TaskEntity> created = taskService.addBatchSubtasks(taskId, subtasks, userPrincipal.getId());
            return ResponseEntity.ok(created);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{taskId}/logs")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'VIEWER')")
    public ResponseEntity<List<TaskLogEntity>> getTaskLogs(@PathVariable("taskId") String taskId) {
        List<TaskLogEntity> logs = taskService.getTaskLogs(taskId);
        return ResponseEntity.ok(logs);
    }

    @PatchMapping("/{taskId}/toggle-done")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> toggleSubtaskDone(
            @PathVariable("taskId") String taskId,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            TaskEntity updated = taskService.toggleTaskDone(taskId, userPrincipal.getId());
            return ResponseEntity.ok(updated);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{taskId}/files")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'VIEWER')")
    public ResponseEntity<List<TaskFileEntity>> getTaskFiles(@PathVariable("taskId") String taskId) {
        return ResponseEntity.ok(taskService.getTaskFiles(taskId));
    }

    @PostMapping("/{taskId}/files")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> addTaskFile(
            @PathVariable("taskId") String taskId,
            @RequestBody TaskFileEntity file,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            TaskFileEntity saved = taskService.saveTaskFile(taskId, file, userPrincipal != null ? userPrincipal.getId() : null);
            return ResponseEntity.ok(saved);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{taskId}/files/{fileId}")
    @PreAuthorize("@securityService.hasTaskRole(#taskId, 'MEMBER')")
    public ResponseEntity<?> deleteTaskFile(@PathVariable("taskId") String taskId, @PathVariable("fileId") String fileId) {
        try {
            taskService.deleteTaskFile(taskId, fileId);
            return ResponseEntity.ok(Map.of("message", "Xóa tệp tin thành công"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
