package com.example.smartmanager.ai;

import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiReportServiceTest {

    @Mock
    private AiService aiService;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private SetOperations<String, String> setOperations;
    @Mock
    private SimpMessagingTemplate messagingTemplate;
    @Mock
    private NotificationService notificationService;
    @Mock
    private ProjectRepository projectRepository;

    private AiReportService aiReportService;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(redisTemplate.opsForSet()).thenReturn(setOperations);
        aiReportService = new AiReportService(
                aiService,
                redisTemplate,
                messagingTemplate,
                notificationService,
                projectRepository
        );
    }

    @Test
    void executeReportJob_notifiesRequesterWhenAway() {
        UUID projectId = UUID.randomUUID();
        String userId = UUID.randomUUID().toString();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setName("Homix Alpha");

        when(aiService.generateDailyProjectSummary(projectId.toString(), "vi"))
                .thenReturn("[{\"title\":\"OK\"}]");
        when(setOperations.members("ai_report:requesters:" + projectId + ":vi"))
                .thenReturn(Set.of(userId));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(redisTemplate.hasKey("ai_report:viewing:" + projectId + ":" + userId)).thenReturn(false);

        aiReportService.executeReportJob(projectId.toString(), "vi");

        verify(messagingTemplate).convertAndSend(eq("/topic/projects/" + projectId), any(Map.class));
        verify(notificationService).createNotificationWithNav(
                eq(userId),
                eq("Báo cáo AI đã hoàn thành"),
                contains("Homix Alpha"),
                eq("AI_REPORT"),
                isNull(),
                eq(projectId),
                isNull(),
                isNull()
        );
        verify(redisTemplate).delete("ai_report:lock:" + projectId + ":vi");
    }

    @Test
    void executeReportJob_skipsNotificationWhenRequesterIsViewingModal() {
        UUID projectId = UUID.randomUUID();
        String userId = UUID.randomUUID().toString();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setName("Homix Beta");

        when(aiService.generateDailyProjectSummary(projectId.toString(), "en"))
                .thenReturn("[{\"title\":\"Done\"}]");
        when(setOperations.members("ai_report:requesters:" + projectId + ":en"))
                .thenReturn(Set.of(userId));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(redisTemplate.hasKey("ai_report:viewing:" + projectId + ":" + userId)).thenReturn(true);

        aiReportService.executeReportJob(projectId.toString(), "en");

        verify(messagingTemplate).convertAndSend(eq("/topic/projects/" + projectId), any(Map.class));
        verify(notificationService, never()).createNotificationWithNav(
                anyString(), anyString(), anyString(), anyString(), any(), any(), any(), any()
        );
    }

    @Test
    void startReportGeneration_returnsRunningWithoutDuplicateJobWhenLocked() {
        String projectId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        String runningJson = "{\"status\":\"RUNNING\",\"projectId\":\"" + projectId + "\",\"lang\":\"vi\",\"stale\":false}";

        when(valueOperations.get("ai_report:state:" + projectId + ":vi")).thenReturn(runningJson);
        when(redisTemplate.hasKey("ai_report:lock:" + projectId + ":vi")).thenReturn(true);

        AiReportService.ReportStatusResponse res =
                aiReportService.startReportGeneration(projectId, "vi", userId, false);

        assertEquals("RUNNING", res.getStatus());
        verify(setOperations).add("ai_report:requesters:" + projectId + ":vi", userId);
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }
}
