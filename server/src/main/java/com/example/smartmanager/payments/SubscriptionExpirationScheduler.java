package com.example.smartmanager.payments;

import com.example.smartmanager.notifications.NotificationService;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionExpirationScheduler {

    private final UserRepository userRepository;
    private final NotificationService notificationService;

    /**
     * Quét định kỳ mỗi 1 giờ để tự động hạ cấp các tài khoản PRO / ENTERPRISE đã hết hạn về gói FREE.
     */
    @Scheduled(fixedRate = 3600000)
    @Transactional
    public void expireOverdueSubscriptions() {
        LocalDateTime now = LocalDateTime.now();
        List<UserEntity> expiredUsers = userRepository.findBySubscriptionPlanNotAndSubscriptionExpiresAtBefore("FREE", now);

        if (expiredUsers.isEmpty()) {
            return;
        }

        log.info("💳 [SubscriptionScheduler] Phát hiện {} tài khoản hết hạn gói VIP. Đang chuyển về gói FREE...", expiredUsers.size());
        for (UserEntity user : expiredUsers) {
            String oldPlan = user.getSubscriptionPlan();
            user.setSubscriptionPlan("FREE");
            user.setSubscriptionExpiresAt(null);
            userRepository.save(user);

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
        }
    }
}
