package com.example.smartmanager.tasks.schedulers;

import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.projects.ProjectEntity;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskEntity;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Component
@Slf4j
public class TaskDeadlineReminderScheduler {

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:homixspace@gmail.com}")
    private String fromEmail;

    @Value("${app.public-url:http://localhost:3000}")
    private String appPublicUrl;

    @Scheduled(cron = "0 */1 * * * *")
    public void sendTaskDeadlineReminders() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime tomorrow = now.plusDays(1);
        List<TaskEntity> nearDeadlineTasks = taskRepository
                .findByStatusNotAndAssigneeIdIsNotNullAndDueDateBetweenAndRemindedFalse("DONE", now, tomorrow);

        if (nearDeadlineTasks.isEmpty()) {
            return;
        }

        log.info("⏰ [Scheduler] Phát hiện {} công việc sắp đến hạn cần gửi nhắc nhở.", nearDeadlineTasks.size());

        for (TaskEntity task : nearDeadlineTasks) {
            Optional<UserEntity> assigneeOpt = userRepository.findById(task.getAssigneeId());
            if (assigneeOpt.isEmpty()) {
                continue;
            }
            UserEntity assignee = assigneeOpt.get();
            String projectName = projectRepository.findById(task.getProjectId())
                    .map(ProjectEntity::getName)
                    .orElse("Dự án");

            // Mark reminded in its own short transaction BEFORE external SMTP I/O so rollback never causes spam
            Boolean claimed = transactionTemplate.execute(status -> {
                Optional<TaskEntity> freshOpt = taskRepository.findById(task.getId());
                if (freshOpt.isEmpty() || Boolean.TRUE.equals(freshOpt.get().getReminded())
                        || "DONE".equalsIgnoreCase(freshOpt.get().getStatus())) {
                    return false;
                }
                TaskEntity fresh = freshOpt.get();
                fresh.setReminded(true);
                taskRepository.save(fresh);
                return true;
            });

            if (!Boolean.TRUE.equals(claimed)) {
                continue;
            }

            try {
                notificationService.createNotificationWithNav(
                        assignee.getId().toString(),
                        "⏰ Công việc sắp đến hạn",
                        "Công việc \"" + task.getTitle() + "\" trong dự án \"" + projectName + "\" sẽ đến hạn vào " + task.getDueDate(),
                        "DEADLINE",
                        null,
                        task.getProjectId(),
                        task.getId(),
                        null
                );
            } catch (Exception e) {
                log.warn("Lỗi gửi thông báo nhắc hạn cho task ID {}: {}", task.getId(), e.getMessage());
            }

            if (assignee.getEmail() != null && !assignee.getEmail().isBlank()) {
                sendEmailReminder(assignee.getEmail(), assignee.getFullname(), task.getTitle(), task.getDueDate(), projectName);
            }
        }
    }

    private void sendEmailReminder(String recipientEmail, String recipientName, String taskTitle, LocalDateTime dueDate, String projectName) {
        if (mailSender == null) {
            log.info("✅ [Deadline Reminder Email Simulation] Nhắc công việc \"{}\" tới {}", taskTitle, recipientEmail);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail, "Homix v2.0 Ecosystem");
            helper.setTo(recipientEmail);
            helper.setSubject("⏰ Nhắc nhở: Công việc sắp đến hạn - " + taskTitle);

            String safeRecipient = HtmlUtils.htmlEscape(recipientName != null ? recipientName : "");
            String safeProject = HtmlUtils.htmlEscape(projectName != null ? projectName : "Dự án");
            String safeTitle = HtmlUtils.htmlEscape(taskTitle != null ? taskTitle : "");
            String safeDue = HtmlUtils.htmlEscape(dueDate != null ? dueDate.toString() : "");

            String htmlContent = String.format("""
                <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e0e0e0; border-radius: 12px;">
                    <h2 style="color: #ef4444; text-align: center;">⏰ Nhắc Nhở Công Việc Sắp Đến Hạn</h2>
                    <p>Xin chào <strong>%s</strong>,</p>
                    <p>Chúng tôi xin nhắc nhở bạn có một công việc được phân công sắp đến hạn hoàn thành trong dự án <strong>"%s"</strong>:</p>
                    <div style="background-color: #fef2f2; padding: 15px; border-left: 4px solid #ef4444; border-radius: 6px; margin: 20px 0;">
                        <h3 style="margin: 0 0 10px 0; color: #991b1b;">%s</h3>
                        <p style="margin: 0; font-size: 14px; color: #7f1d1d;"><strong>Hạn chót:</strong> %s</p>
                    </div>
                    <p>Vui lòng cập nhật tiến độ công việc trên hệ thống Homix v2.0.</p>
                    <div style="text-align: center; margin: 30px 0;">
                        <a href="%s" style="background-color: #6366f1; color: white; padding: 12px 24px; text-decoration: none; border-radius: 8px; font-weight: bold;">Truy Cập Hệ Thống</a>
                    </div>
                    <hr style="border: none; border-top: 1px solid #eee;" />
                    <p style="font-size: 11px; color: #888; text-align: center;">Email này được gửi tự động từ hệ thống Homix v2.0 Ecosystem (%s).</p>
                </div>
                """, safeRecipient, safeProject, safeTitle, safeDue, appPublicUrl, fromEmail);

            helper.setText(htmlContent, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("⚠️ Gửi email nhắc nhở không thành công (kiểm tra SPRING_MAIL_PASSWORD): {}", e.getMessage());
        }
    }
}
