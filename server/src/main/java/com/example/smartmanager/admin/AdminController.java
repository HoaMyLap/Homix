package com.example.smartmanager.admin;

import com.example.smartmanager.auth.UserPrincipal;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final UserRepository userRepository;

    private void checkSystemAdmin(UserPrincipal userPrincipal) {
        if (userPrincipal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
        }
        UserEntity user = userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản"));
        if (!"ADMIN".equalsIgnoreCase(user.getSystemRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Admin Hệ Thống mới có quyền truy cập trang quản trị này.");
        }
    }

    @GetMapping("/stats")
    public ResponseEntity<?> getDashboardStats(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        checkSystemAdmin(userPrincipal);
        return ResponseEntity.ok(adminService.getDashboardStats());
    }

    @GetMapping("/users")
    public ResponseEntity<?> getAllUsers(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        checkSystemAdmin(userPrincipal);
        return ResponseEntity.ok(adminService.getAllUsers());
    }

    @PutMapping("/users/{userId}/plan")
    public ResponseEntity<?> updateUserPlan(
            @PathVariable("userId") String userId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        checkSystemAdmin(userPrincipal);
        Object planObj = body != null ? body.get("plan") : null;
        String plan = (planObj != null && !planObj.toString().isBlank()) ? planObj.toString().trim() : "FREE";

        Integer days = 365;
        Object daysObj = body != null ? body.get("days") : null;
        if (daysObj != null && !daysObj.toString().isBlank()) {
            try {
                days = Integer.parseInt(daysObj.toString().trim());
                if (days <= 0) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Số ngày hiệu lực phải lớn hơn 0"));
                }
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "Số ngày hiệu lực không hợp lệ"));
            }
        }

        UserEntity updated = adminService.updateUserPlan(userId, plan, days);
        return ResponseEntity.ok(Map.of(
                "message", "Cập nhật gói VIP thành công",
                "userId", updated.getId().toString(),
                "plan", updated.getSubscriptionPlan()
        ));
    }

    @PutMapping("/users/{userId}/role")
    public ResponseEntity<?> updateUserRole(
            @PathVariable("userId") String userId,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        checkSystemAdmin(userPrincipal);
        String role = (body != null && body.get("systemRole") != null && !body.get("systemRole").isBlank())
                ? body.get("systemRole").trim()
                : "USER";

        if (userId.equals(userPrincipal.getId()) && !"ADMIN".equalsIgnoreCase(role)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Không thể tự hạ quyền Admin hệ thống của chính mình."));
        }

        UserEntity updated = adminService.updateUserSystemRole(userId, role);
        return ResponseEntity.ok(Map.of(
                "message", "Cập nhật vai trò hệ thống thành công",
                "userId", updated.getId().toString(),
                "systemRole", updated.getSystemRole()
        ));
    }

    @GetMapping("/payments")
    public ResponseEntity<?> getAllPayments(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        checkSystemAdmin(userPrincipal);
        return ResponseEntity.ok(adminService.getAllPayments());
    }
}
