package com.example.smartmanager.email;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "app.workers.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class EmailWorker {

    public static final String QUEUE_NAME = "email-invitations-queue";
    private static final int MAX_RETRIES = 3;

    private final RedisTemplate<String, Object> redisTemplate;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:homixspace@gmail.com}")
    private String fromEmail;

    @Value("${app.public-url:http://localhost:3000}")
    private String appPublicUrl;

    private ExecutorService listenerExecutor;
    private ExecutorService senderExecutor;
    private volatile boolean running = true;

    public EmailWorker(@Qualifier("redisTemplate") RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @PostConstruct
    public void startWorker() {
        listenerExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "homix-email-listener");
            t.setDaemon(true);
            return t;
        });
        senderExecutor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "homix-email-sender");
            t.setDaemon(true);
            return t;
        });
        listenerExecutor.submit(this::listenToQueue);
        log.info("Email Background Queue Worker đã được khởi chạy với tài khoản từ: {}", fromEmail);
    }

    private void listenToQueue() {
        while (running && !Thread.currentThread().isInterrupted()) {
            try {
                Object rawJob = redisTemplate.opsForList().rightPop(QUEUE_NAME, 5, TimeUnit.SECONDS);
                if (rawJob != null) {
                    EmailJob job = null;
                    if (rawJob instanceof EmailJob ej) {
                        job = ej;
                    } else if (rawJob instanceof Map<?, ?> map) {
                        Object inviterVal = map.get("inviterEmail") != null ? map.get("inviterEmail") : map.get("inviterName");
                        job = new EmailJob(
                            map.get("recipientEmail") != null ? map.get("recipientEmail").toString() : null,
                            map.get("workspaceId") != null ? map.get("workspaceId").toString() : null,
                            map.get("workspaceName") != null ? map.get("workspaceName").toString() : null,
                            map.get("role") != null ? map.get("role").toString() : null,
                            inviterVal != null ? inviterVal.toString() : "Admin",
                            map.get("subject") != null ? map.get("subject").toString() : null,
                            map.get("content") != null ? map.get("content").toString() : null
                        );
                    }
                    if (job != null && job.getRecipientEmail() != null && !job.getRecipientEmail().isBlank()) {
                        final EmailJob taskJob = job;
                        senderExecutor.submit(() -> processEmailJob(taskJob));
                    }
                }
            } catch (Exception e) {
                if (running) {
                    log.error("Lỗi xảy ra trong Email Queue Worker: {}", e.getMessage());
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }

    public void processEmailJob(EmailJob job) {
        log.info("📧 [Email Background Job] Đang thực thi gửi mail mời từ {} tới: {} | Workspace: {} | Role: {}",
                fromEmail, job.getRecipientEmail(), job.getWorkspaceName(), job.getRole());

        if (mailSender == null) {
            log.info("✅ [Email Background Job Simulation] Gửi thành công email mời tham gia \"{}\" tới {}",
                    job.getWorkspaceName(), job.getRecipientEmail());
            return;
        }

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setFrom(fromEmail, "Homix v2.0 Ecosystem");
                helper.setTo(job.getRecipientEmail());

                String subject = (job.getSubject() != null && !job.getSubject().isBlank())
                        ? job.getSubject()
                        : "Lời mời tham gia không gian làm việc: " + job.getWorkspaceName();
                helper.setSubject(subject);

                String safeRecipient = HtmlUtils.htmlEscape(job.getRecipientEmail());
                String safeWorkspace = HtmlUtils.htmlEscape(job.getWorkspaceName() != null ? job.getWorkspaceName() : "Workspace");
                String safeRole = HtmlUtils.htmlEscape(job.getRole() != null ? job.getRole() : "MEMBER");
                String safeExtra = (job.getContent() != null && !job.getContent().isBlank())
                        ? "<p>" + HtmlUtils.htmlEscape(job.getContent()) + "</p>"
                        : "";

                String htmlContent = String.format("""
                    <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e0e0e0; border-radius: 12px;">
                        <h2 style="color: #6366f1; text-align: center;">Lời Mời Tham Gia Workspace - Homix v2.0</h2>
                        <p>Xin chào <strong>%s</strong>,</p>
                        <p>Bạn đã nhận được lời mời tham gia không gian làm việc <strong>"%s"</strong> với vai trò <strong>%s</strong> trên hệ thống Homix v2.0.</p>
                        %s
                        <div style="text-align: center; margin: 30px 0;">
                            <a href="%s/login" style="background-color: #6366f1; color: white; padding: 12px 24px; text-decoration: none; border-radius: 8px; font-weight: bold;">Đăng Nhập Trải Nghiệm Ngay</a>
                        </div>
                        <hr style="border: none; border-top: 1px solid #eee;" />
                        <p style="font-size: 11px; color: #888; text-align: center;">Email này được gửi tự động từ hệ thống Homix v2.0 Ecosystem (%s).</p>
                    </div>
                    """, safeRecipient, safeWorkspace, safeRole, safeExtra, appPublicUrl, fromEmail);

                helper.setText(htmlContent, true);
                mailSender.send(message);
                log.info("✅ [Email Background Job] Gửi THÀNH CÔNG email thực tế tới {} qua {}", job.getRecipientEmail(), fromEmail);
                return;
            } catch (Exception e) {
                log.warn("⚠️ Gửi email thực tế thất bại (Lần {}/{}, kiểm tra SPRING_MAIL_PASSWORD): {}", attempt, MAX_RETRIES, e.getMessage());
                if (attempt < MAX_RETRIES) {
                    try {
                        Thread.sleep(1000L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        }
    }

    @PreDestroy
    public void stopWorker() {
        running = false;
        shutdownExecutor(listenerExecutor);
        shutdownExecutor(senderExecutor);
    }

    private void shutdownExecutor(ExecutorService exec) {
        if (exec == null) return;
        exec.shutdown();
        try {
            if (!exec.awaitTermination(5, TimeUnit.SECONDS)) {
                exec.shutdownNow();
            }
        } catch (InterruptedException e) {
            exec.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
