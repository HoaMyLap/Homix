package com.example.smartmanager.payments;

import com.example.smartmanager.email.EmailService;
import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionExpirationScheduler {

    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final TransactionTemplate transactionTemplate;

    /**
     * Quét định kỳ mỗi 1 giờ để tự động hạ cấp các tài khoản PRO / ENTERPRISE đã hết hạn về gói FREE.
     * Tách transaction cho từng user để lỗi thông báo không rollback cả batch.
     */
    @Scheduled(fixedRate = 3600000)
    public void expireOverdueSubscriptions() {
        LocalDateTime now = LocalDateTime.now();
        List<UserEntity> expiredUsers = userRepository.findBySubscriptionPlanNotAndSubscriptionExpiresAtBefore("FREE", now);

        if (expiredUsers.isEmpty()) {
            return;
        }

        log.info("💳 [SubscriptionScheduler] Phát hiện {} tài khoản hết hạn gói VIP. Đang chuyển về gói FREE...", expiredUsers.size());
        for (UserEntity user : expiredUsers) {
            String oldPlan = user.getSubscriptionPlan();
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    userRepository.findById(user.getId()).ifPresent(freshUser -> {
                        freshUser.setSubscriptionPlan("FREE");
                        freshUser.setSubscriptionExpiresAt(null);
                        freshUser.setSubscriptionAutoRenew(true);
                        userRepository.save(freshUser);
                    });
                });

                try {
                    notificationService.createNotification(
                            user.getId().toString(),
                            "Gói dịch vụ " + oldPlan + " đã hết hạn",
                            "Gói dịch vụ trả phí của bạn đã hết hạn sử dụng và được chuyển về Gói Miễn Phí (FREE). Bạn có thể gia hạn bất cứ lúc nào.",
                            "SYSTEM"
                    );
                } catch (Exception e) {
                    log.warn("Không thể gửi thông báo hết hạn gói cho user {}: {}", user.getId(), e.getMessage());
                }
            } catch (Exception e) {
                log.error("Lỗi hạ cấp gói VIP cho user {}: {}", user.getId(), e.getMessage());
            }
        }
    }

    /**
     * Quét mỗi ngày 1 lần lúc 08:00 để nhắc gia hạn các tài khoản sắp hết hạn trong 3 ngày tới.
     */
    @Scheduled(cron = "0 0 8 * * *")
    public void remindExpiringSubscriptions() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime threeDaysLater = now.plusDays(3);
        List<UserEntity> expiringUsers = userRepository.findBySubscriptionPlanNotAndSubscriptionExpiresAtBetween("FREE", now, threeDaysLater);
        for (UserEntity user : expiringUsers) {
            try {
                long daysLeft = Math.max(1, Duration.between(now, user.getSubscriptionExpiresAt()).toDays());
                emailService.sendVipExpirationReminderEmail(
                        user.getEmail(),
                        user.getFullname(),
                        user.getSubscriptionPlan(),
                        (int) daysLeft
                );
            } catch (Exception e) {
                log.warn("Không thể gửi email nhắc gia hạn cho user {}: {}", user.getId(), e.getMessage());
            }
        }
    }
}
