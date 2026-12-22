package com.example.smartmanager.contact;

import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/contact")
@RequiredArgsConstructor
@Slf4j
public class ContactController {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:homixspace@gmail.com}")
    private String fromEmail;

    private final ExecutorService contactMailExecutor = Executors.newFixedThreadPool(2);

    @PreDestroy
    public void shutdownExecutor() {
        contactMailExecutor.shutdown();
    }

    @PostMapping
    public ResponseEntity<?> submitContact(@RequestBody Map<String, String> body) {
        String fullname = body != null && body.get("fullname") != null ? body.get("fullname").trim() : "";
        String email = body != null && body.get("email") != null ? body.get("email").trim() : "";
        String phone = body != null && body.get("phone") != null ? body.get("phone").trim() : "";
        String subject = body != null && body.get("subject") != null ? body.get("subject").trim() : "";
        String message = body != null && body.get("message") != null ? body.get("message").trim() : "";

        if (fullname.isEmpty() || fullname.length() > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "Họ tên không hợp lệ (1-100 ký tự)."));
        }
        if (email.isEmpty() || email.length() > 255 || !EMAIL_PATTERN.matcher(email).matches()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Địa chỉ email không hợp lệ."));
        }
        if (subject.isEmpty() || subject.length() > 200) {
            return ResponseEntity.badRequest().body(Map.of("error", "Chủ đề không hợp lệ (1-200 ký tự)."));
        }
        if (message.isEmpty() || message.length() > 5000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Nội dung liên hệ không hợp lệ (1-5000 ký tự)."));
        }

        final String safeName = HtmlUtils.htmlEscape(fullname);
        final String safeEmail = HtmlUtils.htmlEscape(email);
        final String safePhone = HtmlUtils.htmlEscape(phone.isEmpty() ? "N/A" : phone);
        final String safeSubject = HtmlUtils.htmlEscape(subject);
        final String safeMessage = HtmlUtils.htmlEscape(message).replace("\n", "<br/>");

        log.info("📩 [Contact API] Nhận tin nhắn liên hệ mới từ {}: {}", fullname, email);

        if (mailSender != null) {
            contactMailExecutor.submit(() -> {
                try {
                    // 1. Send notification email to Support Desk (never send attacker-injected HTML to arbitrary 3rd parties)
                    MimeMessage adminMsg = mailSender.createMimeMessage();
                    MimeMessageHelper adminHelper = new MimeMessageHelper(adminMsg, true, "UTF-8");
                    adminHelper.setFrom(fromEmail, "Homix Support Form");
                    adminHelper.setTo(fromEmail);
                    adminHelper.setSubject("[LIÊN HỆ MỚI] " + subject + " - " + fullname);
                    adminHelper.setText(String.format("""
                        <h3>Tin nhắn liên hệ mới từ Website Homix v2.0</h3>
                        <p><strong>Họ tên:</strong> %s</p>
                        <p><strong>Email khách hàng:</strong> %s</p>
                        <p><strong>Số điện thoại:</strong> %s</p>
                        <p><strong>Chủ đề:</strong> %s</p>
                        <p><strong>Nội dung:</strong></p>
                        <blockquote style="background:#f4f4f5; padding:12px; border-left:4px solid #6366f1;">%s</blockquote>
                        """, safeName, safeEmail, safePhone, safeSubject, safeMessage), true);
                    mailSender.send(adminMsg);
                    log.info("✅ [Contact Mail] Đã gửi email thông báo tới bàn CSKH ({})", fromEmail);

                    // 2. Send sanitized confirmation email to Customer
                    MimeMessage custMsg = mailSender.createMimeMessage();
                    MimeMessageHelper custHelper = new MimeMessageHelper(custMsg, true, "UTF-8");
                    custHelper.setFrom(fromEmail, "Homix v2.0 Ecosystem");
                    custHelper.setTo(email);
                    custHelper.setSubject("Cảm ơn bạn đã liên hệ Homix v2.0 Ecosystem");
                    custHelper.setText(String.format("""
                        <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e0e0e0; border-radius: 12px;">
                            <h2 style="color: #6366f1; text-align: center;">Homix v2.0 Support Team</h2>
                            <p>Xin chào <strong>%s</strong>,</p>
                            <p>Chúng tôi đã nhận được thông điệp của bạn về chủ đề: <strong>"%s"</strong>.</p>
                            <p>Đội ngũ kỹ thuật &amp; CSKH Homix v2.0 sẽ phản hồi tới bạn qua email này trong thời gian sớm nhất (tối đa 24 giờ).</p>
                            <hr style="border: none; border-top: 1px solid #eee; margin: 20px 0;" />
                            <p style="font-size: 11px; color: #888; text-align: center;">Hotline hỗ trợ 24/7: 1900 6868 | Email: homixspace@gmail.com</p>
                        </div>
                        """, safeName, safeSubject), true);
                    mailSender.send(custMsg);
                } catch (Exception e) {
                    log.error("❌ [Contact Mail Exception] Lỗi gửi email liên hệ qua Gmail SMTP: {}", e.getMessage());
                }
            });
        } else {
            log.warn("⚠️ JavaMailSender is NULL! Mail service is not configured.");
        }

        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Cảm ơn bạn đã gửi liên hệ! Đội ngũ Homix v2.0 đã nhận thông tin và sẽ phản hồi trong vòng 24h qua email " + email
        ));
    }
}
