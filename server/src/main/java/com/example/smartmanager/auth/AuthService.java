package com.example.smartmanager.auth;

import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    public static final String OAUTH_NO_PASSWORD_PREFIX = "OAUTH_NO_PASSWORD:";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final TokenBlacklistService tokenBlacklistService;

    @Value("${app.bootstrap-admin-emails:}")
    private String bootstrapAdminEmailsConfig;

    @Value("${app.google.client-id:${GOOGLE_CLIENT_ID:}}")
    private String googleClientId;

    private final RestTemplate googleRestTemplate = createGoogleRestTemplate();

    private static RestTemplate createGoogleRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        return new RestTemplate(factory);
    }

    public void logout(String bearerToken) {
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            String token = bearerToken.substring(7).trim();
            if (!token.isEmpty() && tokenProvider.validateToken(token)) {
                long remainingMs = tokenProvider.getRemainingExpirationMs(token);
                if (remainingMs > 0) {
                    tokenBlacklistService.blacklistToken(token, remainingMs);
                }
            }
        }
    }

    private Set<String> getBootstrapAdminEmails() {
        if (bootstrapAdminEmailsConfig == null || bootstrapAdminEmailsConfig.isBlank()) {
            return Collections.emptySet();
        }
        return Arrays.stream(bootstrapAdminEmailsConfig.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    private boolean isBootstrapAdminEmail(String email) {
        if (email == null) return false;
        return getBootstrapAdminEmails().contains(email.trim().toLowerCase(Locale.ROOT));
    }

    private String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email không được để trống");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String sanitizeAvatarUrl(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return null;
        }
        String trimmed = avatarUrl.trim();
        if (trimmed.startsWith("https://") || trimmed.startsWith("http://") || trimmed.startsWith("/")) {
            return trimmed;
        }
        throw new IllegalArgumentException("URL ảnh đại diện không hợp lệ");
    }

    @Transactional
    public UserEntity register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.getEmail());
        if (request.getPassword() == null || request.getPassword().trim().length() < 6) {
            throw new IllegalArgumentException("Mật khẩu phải có tối thiểu 6 ký tự hợp lệ");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail) || userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email đã tồn tại trong hệ thống");
        }

        UserEntity user = new UserEntity();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setFullname(request.getFullname().trim());
        user.setAvatarUrl(sanitizeAvatarUrl(request.getAvatarUrl()));
        // Never auto-grant ADMIN role on unverified public registration
        user.setSystemRole("USER");
        user.setSubscriptionPlan("FREE");

        return userRepository.save(user);
    }

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.getEmail());
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .or(() -> userRepository.findByEmail(normalizedEmail))
                .orElseThrow(() -> new IllegalArgumentException("Email hoặc mật khẩu không chính xác"));

        if (user.getPasswordHash() == null || user.getPasswordHash().startsWith(OAUTH_NO_PASSWORD_PREFIX)) {
            throw new IllegalArgumentException("Tài khoản này đăng nhập bằng Google. Vui lòng tiếp tục với Google hoặc đặt mật khẩu trong Hồ sơ.");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Email hoặc mật khẩu không chính xác");
        }

        String token = tokenProvider.generateToken(user.getEmail());
        return new AuthResponse(token, user.getEmail(), user.getFullname(), user.getId().toString());
    }

    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void initSystemAdmin() {
        try {
            for (String adminEmail : getBootstrapAdminEmails()) {
                userRepository.findByEmailIgnoreCase(adminEmail).ifPresent(user -> {
                    if (!"ADMIN".equalsIgnoreCase(user.getSystemRole())) {
                        user.setSystemRole("ADMIN");
                        user.setSubscriptionPlan("ENTERPRISE");
                        userRepository.save(user);
                        log.info("System ADMIN role bootstrapped for: {}", user.getEmail());
                    }
                });
            }
        } catch (Exception e) {
            log.warn("Init system admin error: {}", e.getMessage());
        }
    }

    @Transactional
    public AuthResponse googleLogin(Map<String, String> body) {
        String credential = body != null ? body.get("credential") : null;
        if (credential == null || credential.trim().isEmpty()) {
            credential = body != null ? body.get("idToken") : null;
        }
        if (credential == null || credential.trim().isEmpty()) {
            throw new IllegalArgumentException("Mã xác thực Google không được để trống.");
        }
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new IllegalArgumentException("Hệ thống chưa cấu hình GOOGLE_CLIENT_ID để xác thực đăng nhập Google.");
        }

        try {
            String verifyUrl = UriComponentsBuilder
                    .fromHttpUrl("https://oauth2.googleapis.com/tokeninfo")
                    .queryParam("id_token", credential.trim())
                    .toUriString();

            ResponseEntity<Map<String, Object>> response = googleRestTemplate.exchange(
                    verifyUrl,
                    HttpMethod.GET,
                    null,
                    new ParameterizedTypeReference<>() {}
            );
            Map<String, Object> tokenInfo = response.getBody();

            if (tokenInfo == null || !tokenInfo.containsKey("email")) {
                throw new IllegalArgumentException("Mã xác thực Google không hợp lệ hoặc đã hết hạn.");
            }

            // Strictly validate audience (aud) against configured GOOGLE_CLIENT_ID
            String aud = tokenInfo.get("aud") != null ? tokenInfo.get("aud").toString() : null;
            if (!googleClientId.trim().equals(aud)) {
                log.warn("Từ chối Google ID Token sai audience (aud={})", aud);
                throw new IllegalArgumentException("Mã xác thực Google không thuộc ứng dụng này.");
            }

            // Fail-closed check for email_verified
            Object emailVerified = tokenInfo.get("email_verified");
            if (!"true".equalsIgnoreCase(String.valueOf(emailVerified))) {
                throw new IllegalArgumentException("Tài khoản Google chưa được xác minh email.");
            }

            String email = normalizeEmail(String.valueOf(tokenInfo.get("email")));
            String fullname = tokenInfo.get("name") != null && !tokenInfo.get("name").toString().isBlank()
                    ? tokenInfo.get("name").toString().trim()
                    : email.split("@")[0];
            if (fullname.length() > 100) {
                fullname = fullname.substring(0, 100);
            }
            String avatarUrl = tokenInfo.get("picture") != null ? tokenInfo.get("picture").toString() : null;

            boolean isBootstrapAdmin = isBootstrapAdminEmail(email);

            String finalFullname = fullname;
            UserEntity user = userRepository.findByEmailIgnoreCase(email)
                    .or(() -> userRepository.findByEmail(email))
                    .orElseGet(() -> {
                        UserEntity newUser = new UserEntity();
                        newUser.setEmail(email);
                        newUser.setFullname(finalFullname);
                        newUser.setAvatarUrl(sanitizeAvatarUrl(avatarUrl));
                        newUser.setPasswordHash(OAUTH_NO_PASSWORD_PREFIX + UUID.randomUUID());
                        newUser.setSystemRole(isBootstrapAdmin ? "ADMIN" : "USER");
                        newUser.setSubscriptionPlan(isBootstrapAdmin ? "ENTERPRISE" : "FREE");
                        return userRepository.save(newUser);
                    });

            if (isBootstrapAdmin && !"ADMIN".equalsIgnoreCase(user.getSystemRole())) {
                user.setSystemRole("ADMIN");
                user.setSubscriptionPlan("ENTERPRISE");
                user = userRepository.save(user);
            }

            if ((user.getAvatarUrl() == null || user.getAvatarUrl().isEmpty()) && avatarUrl != null) {
                user.setAvatarUrl(sanitizeAvatarUrl(avatarUrl));
                user = userRepository.save(user);
            }

            String token = tokenProvider.generateToken(user.getEmail());
            return new AuthResponse(token, user.getEmail(), user.getFullname(), user.getId().toString());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Đăng nhập Google thất bại: {}", e.getMessage());
            throw new IllegalArgumentException("Đăng nhập bằng Google thất bại. Vui lòng thử lại.");
        }
    }
}
