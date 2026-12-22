package com.example.smartmanager.users;

import com.example.smartmanager.auth.AuthService;
import com.example.smartmanager.auth.JwtTokenProvider;
import com.example.smartmanager.auth.TokenBlacklistService;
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
    private final TokenBlacklistService tokenBlacklistService;
    private final JwtTokenProvider jwtTokenProvider;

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
                        "subscriptionExpiresAt", user.getSubscriptionExpiresAt() != null ? user.getSubscriptionExpiresAt().toString() : "",
                        "subscriptionAutoRenew", !Boolean.FALSE.equals(user.getSubscriptionAutoRenew()),
                        "hasPassword", user.getPasswordHash() != null && !user.getPasswordHash().isBlank() && !user.getPasswordHash().startsWith(AuthService.OAUTH_NO_PASSWORD_PREFIX)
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
        if (fullname.trim().length() > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "Họ tên không được vượt quá 100 ký tự"));
        }
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            String trimmedUrl = avatarUrl.trim();
            if (!trimmedUrl.startsWith("https://") && !trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("/")) {
                return ResponseEntity.badRequest().body(Map.of("error", "URL ảnh đại diện không hợp lệ"));
            }
            avatarUrl = trimmedUrl;
        }

        final String finalAvatarUrl = avatarUrl;
        return userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .map(user -> {
                    user.setFullname(fullname.trim());
                    if (finalAvatarUrl != null) {
                        user.setAvatarUrl(finalAvatarUrl);
                    }
                    UserEntity saved = userRepository.save(user);
                    return ResponseEntity.ok(Map.of(
                            "id", saved.getId().toString(),
                            "email", saved.getEmail(),
                            "fullname", saved.getFullname(),
                            "avatarUrl", saved.getAvatarUrl() != null ? saved.getAvatarUrl() : "",
                            "systemRole", saved.getSystemRole() != null ? saved.getSystemRole() : "USER",
                            "subscriptionPlan", saved.getSubscriptionPlan() != null ? saved.getSubscriptionPlan() : "FREE",
                            "subscriptionExpiresAt", saved.getSubscriptionExpiresAt() != null ? saved.getSubscriptionExpiresAt().toString() : "",
                            "subscriptionAutoRenew", !Boolean.FALSE.equals(saved.getSubscriptionAutoRenew())
                    ));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/me/password")
    public ResponseEntity<?> changePassword(
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        if (userPrincipal == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Vui lòng đăng nhập"));
        }

        String currentPassword = body.get("currentPassword");
        String newPassword = body.get("newPassword");

        if (newPassword == null || newPassword.trim().length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Mật khẩu mới phải có tối thiểu 6 ký tự hợp lệ"));
        }

        UserEntity user = userRepository.findById(UUID.fromString(userPrincipal.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng"));

        boolean hasLocalPassword = user.getPasswordHash() != null
                && !user.getPasswordHash().isBlank()
                && !user.getPasswordHash().startsWith(AuthService.OAUTH_NO_PASSWORD_PREFIX);

        if (hasLocalPassword) {
            if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Mật khẩu hiện tại không chính xác"));
            }
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        // Revoke current JWT and issue a fresh token so compromised old tokens are invalidated
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String oldToken = authHeader.substring(7).trim();
            long remainingMs = jwtTokenProvider.getRemainingExpirationMs(oldToken);
            if (remainingMs > 0) {
                tokenBlacklistService.blacklistToken(oldToken, remainingMs);
            }
        }
        String newToken = jwtTokenProvider.generateToken(user.getEmail());

        return ResponseEntity.ok(Map.of(
                "message", "Cập nhật mật khẩu thành công",
                "token", newToken
        ));
    }
}
