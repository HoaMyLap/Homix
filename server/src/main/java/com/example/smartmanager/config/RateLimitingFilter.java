package com.example.smartmanager.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitingFilter extends OncePerRequestFilter {

    private final StringRedisTemplate redisTemplate;

    private static final int MAX_AI_REQUESTS_PER_MINUTE = 15;
    private static final int MAX_LOGIN_REQUESTS_PER_MINUTE = 10;
    private static final int MAX_REGISTER_REQUESTS_PER_MINUTE = 5;
    private static final int MAX_CONTACT_REQUESTS_PER_MINUTE = 3;

    private static final DefaultRedisScript<Long> INCR_EXPIRE_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('INCR', KEYS[1]) " +
            "if c == 1 or redis.call('TTL', KEYS[1]) < 0 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) end " +
            "return c",
            Long.class
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getRequestURI();
        String bucket = null;
        int limit = 0;

        boolean isLightweightAiStatusOrHeartbeat = path.endsWith("/summary/status") || path.endsWith("/summary/viewing");
        if ((!isLightweightAiStatusOrHeartbeat && path.startsWith("/api/ai/"))
                || path.endsWith("/ai-subtasks")
                || path.endsWith("/suggest-subtasks")) {
            bucket = "ai";
            limit = MAX_AI_REQUESTS_PER_MINUTE;
        } else if (path.equals("/api/auth/login") && "POST".equalsIgnoreCase(request.getMethod())) {
            bucket = "login";
            limit = MAX_LOGIN_REQUESTS_PER_MINUTE;
        } else if (path.equals("/api/auth/register") && "POST".equalsIgnoreCase(request.getMethod())) {
            bucket = "register";
            limit = MAX_REGISTER_REQUESTS_PER_MINUTE;
        } else if (path.startsWith("/api/contact") && "POST".equalsIgnoreCase(request.getMethod())) {
            bucket = "contact";
            limit = MAX_CONTACT_REQUESTS_PER_MINUTE;
        }

        if (bucket != null) {
            try {
                String clientIp = getClientIp(request);
                String key = "ratelimit:" + bucket + ":" + clientIp;

                Long currentCount = redisTemplate.execute(
                        INCR_EXPIRE_SCRIPT,
                        Collections.singletonList(key),
                        "60"
                );

                if (currentCount != null && currentCount > limit) {
                    log.warn("⚠️ [Rate Limiter] Limit exceeded ({}/{}) for IP: {} on {}", currentCount, limit, clientIp, path);
                    response.setStatus(429);
                    response.setContentType("application/json");
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write(
                            "{\"error\": \"Bạn đã vượt quá giới hạn " + limit + " yêu cầu / phút. Vui lòng chờ 60 giây và thử lại.\"}"
                    );
                    return;
                }
            } catch (Exception e) {
                log.warn("⚠️ [Rate Limiter] Không thể kết nối Redis để kiểm tra giới hạn tần suất: {}", e.getMessage());
            }
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Trust X-Real-IP set by Nginx reverse proxy, or fall back to rightmost X-Forwarded-For / remoteAddr
     * to prevent trivial client-side X-Forwarded-For spoofing.
     */
    private String getClientIp(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String xfHeader = request.getHeader("X-Forwarded-For");
        if (xfHeader != null && !xfHeader.isBlank()) {
            String[] parts = xfHeader.split(",");
            return parts[parts.length - 1].trim();
        }
        return request.getRemoteAddr();
    }
}
