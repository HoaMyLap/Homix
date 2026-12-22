package com.example.smartmanager.admin;

import com.example.smartmanager.payments.PaymentOrderEntity;
import com.example.smartmanager.payments.PaymentOrderRepository;
import com.example.smartmanager.projects.ProjectRepository;
import com.example.smartmanager.tasks.TaskRepository;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.example.smartmanager.workspaces.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminService {

    private static final Set<String> VALID_PLANS = Set.of("FREE", "PRO", "ENTERPRISE");
    private static final Set<String> VALID_ROLES = Set.of("USER", "ADMIN");

    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ProjectRepository projectRepository;
    private final PaymentOrderRepository paymentOrderRepository;

    @Autowired(required = false)
    private TaskRepository taskRepository;

    public Map<String, Object> getDashboardStats() {
        long totalUsers = userRepository.count();
        long proUsers = userRepository.countBySubscriptionPlanIgnoreCase("PRO");
        long enterpriseUsers = userRepository.countBySubscriptionPlanIgnoreCase("ENTERPRISE");

        long totalWorkspaces = workspaceRepository.count();
        long totalProjects = projectRepository.count();
        long totalTasks = taskRepository != null ? taskRepository.count() : 0L;

        long totalOrders = paymentOrderRepository.count();
        long completedOrders = paymentOrderRepository.countCompletedOrders();
        Long totalRevenue = paymentOrderRepository.sumCompletedRevenue();
        if (totalRevenue == null) {
            totalRevenue = 0L;
        }

        List<PaymentOrderEntity> recentOrders = paymentOrderRepository.findTop10ByOrderByCreatedAtDesc();

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalUsers", totalUsers);
        stats.put("proUsers", proUsers);
        stats.put("enterpriseUsers", enterpriseUsers);
        stats.put("totalWorkspaces", totalWorkspaces);
        stats.put("totalProjects", totalProjects);
        stats.put("totalTasks", totalTasks);
        stats.put("totalOrders", totalOrders);
        stats.put("completedOrders", completedOrders);
        stats.put("totalRevenue", totalRevenue);
        stats.put("recentOrders", recentOrders);

        return stats;
    }

    public List<Map<String, Object>> getAllUsers() {
        List<UserEntity> users = userRepository.findAll();
        List<Map<String, Object>> list = new ArrayList<>();
        for (UserEntity u : users) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", u.getId().toString());
            map.put("email", u.getEmail());
            map.put("fullname", u.getFullname());
            map.put("avatarUrl", u.getAvatarUrl() != null ? u.getAvatarUrl() : "");
            map.put("systemRole", u.getSystemRole() != null ? u.getSystemRole() : "USER");
            map.put("subscriptionPlan", u.getSubscriptionPlan() != null ? u.getSubscriptionPlan() : "FREE");
            map.put("subscriptionExpiresAt", u.getSubscriptionExpiresAt() != null ? u.getSubscriptionExpiresAt().toString() : "");
            map.put("createdAt", u.getCreatedAt() != null ? u.getCreatedAt().toString() : "");
            list.add(map);
        }
        return list;
    }

    @Transactional
    public UserEntity updateUserPlan(String userId, String plan, Integer customDays) {
        if (plan == null || plan.isBlank()) {
            throw new IllegalArgumentException("Gói dịch vụ không được để trống");
        }
        String normalizedPlan = plan.trim().toUpperCase(Locale.ROOT);
        if (!VALID_PLANS.contains(normalizedPlan)) {
            throw new IllegalArgumentException("Gói dịch vụ không hợp lệ. Chỉ chấp nhận FREE, PRO hoặc ENTERPRISE.");
        }

        UUID uId = UUID.fromString(userId);
        UserEntity user = userRepository.findById(uId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng"));

        user.setSubscriptionPlan(normalizedPlan);
        if ("FREE".equals(normalizedPlan)) {
            user.setSubscriptionExpiresAt(null);
        } else {
            int days = customDays != null && customDays > 0 ? customDays : 365;
            user.setSubscriptionExpiresAt(LocalDateTime.now().plusDays(days));
        }

        return userRepository.save(user);
    }

    @Transactional
    public UserEntity updateUserSystemRole(String userId, String systemRole) {
        if (systemRole == null || systemRole.isBlank()) {
            throw new IllegalArgumentException("Vai trò hệ thống không được để trống");
        }
        String normalizedRole = systemRole.trim().toUpperCase(Locale.ROOT);
        if (!VALID_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Vai trò hệ thống không hợp lệ. Chỉ chấp nhận USER hoặc ADMIN.");
        }

        UUID uId = UUID.fromString(userId);
        UserEntity user = userRepository.findById(uId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng"));

        user.setSystemRole(normalizedRole);
        return userRepository.save(user);
    }

    public List<PaymentOrderEntity> getAllPayments() {
        return paymentOrderRepository.findAllByOrderByCreatedAtDesc();
    }
}
