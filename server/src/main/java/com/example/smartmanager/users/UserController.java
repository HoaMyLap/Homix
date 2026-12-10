package com.example.smartmanager.users;

import com.example.smartmanager.auth.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @GetMapping("/me")
    public ResponseEntity<?> getMyProfile(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        return userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .map(user -> ResponseEntity.ok(Map.of(
                        "id", user.getId().toString(),
                        "email", user.getEmail(),
                        "fullname", user.getFullname(),
                        "avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "",
                        "systemRole", user.getSystemRole() != null ? user.getSystemRole() : "USER",
                        "subscriptionPlan", user.getSubscriptionPlan() != null ? user.getSubscriptionPlan() : "FREE",
                        "subscriptionExpiresAt", user.getSubscriptionExpiresAt() != null ? user.getSubscriptionExpiresAt().toString() : ""
                )))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/me")
    public ResponseEntity<?> updateProfile(
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        String fullname = body.get("fullname");
        String avatarUrl = body.get("avatarUrl");

        if (fullname == null || fullname.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Họ tên không được để trống"));
        }

        return userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .map(user -> {
                    user.setFullname(fullname);
                    if (avatarUrl != null) {
                        user.setAvatarUrl(avatarUrl);
                    }
                    UserEntity saved = userRepository.save(user);
                    return ResponseEntity.ok(Map.of(
                            "id", saved.getId().toString(),
                            "email", saved.getEmail(),
                            "fullname", saved.getFullname(),
                            "avatarUrl", saved.getAvatarUrl() != null ? saved.getAvatarUrl() : "",
                            "subscriptionPlan", saved.getSubscriptionPlan() != null ? saved.getSubscriptionPlan() : "FREE",
                            "subscriptionExpiresAt", saved.getSubscriptionExpiresAt() != null ? saved.getSubscriptionExpiresAt().toString() : ""
                    ));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/me/password")
    public ResponseEntity<?> changePassword(
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập"));
        }

        String currentPassword = body.get("currentPassword");
        String newPassword = body.get("newPassword");

        if (newPassword == null || newPassword.length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Mật khẩu mới phải có tối thiểu 6 ký tự"));
        }

        UserEntity user = userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng"));

        if (user.getPasswordHash() != null && !user.getPasswordHash().isBlank()) {
            if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Mật khẩu hiện tại không chính xác"));
            }
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        return ResponseEntity.ok(Map.of("message", "Cập nhật mật khẩu thành công"));
    }
}
