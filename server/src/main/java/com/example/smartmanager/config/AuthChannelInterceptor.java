package com.example.smartmanager.config;

import com.example.smartmanager.auth.CustomUserDetailsService;
import com.example.smartmanager.auth.JwtTokenProvider;
import com.example.smartmanager.auth.SecurityService;
import com.example.smartmanager.auth.TokenBlacklistService;
import com.example.smartmanager.auth.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuthChannelInterceptor implements ChannelInterceptor {

    private static final Pattern NOTIF_PATTERN = Pattern.compile("^/topic/notifications/([0-9a-fA-F\\-]{36})$");
    private static final Pattern WORKSPACE_PATTERN = Pattern.compile("^/topic/workspaces/([0-9a-fA-F\\-]{36})$");
    private static final Pattern PROJECT_PATTERN = Pattern.compile("^/topic/projects/([0-9a-fA-F\\-]{36})$");
    private static final Pattern CHAT_PATTERN = Pattern.compile("^/topic/chat/(WORKSPACE|PROJECT|workspace|project)/([0-9a-fA-F\\-]{36})$");

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;
    private final CustomUserDetailsService userDetailsService;
    private final SecurityService securityService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring(7).trim();
                if (!tokenBlacklistService.isBlacklisted(token) && jwtTokenProvider.validateToken(token)) {
                    String email = jwtTokenProvider.getEmailFromJWT(token);
                    UserDetails userDetails = userDetailsService.loadUserByUsername(email);
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                    accessor.setUser(authentication);
                    return message;
                }
            }
            log.warn("Từ chối kết nối WebSocket STOMP: Thiếu hoặc sai JWT token");
            throw new AccessDeniedException("Từ chối kết nối WebSocket: Token xác thực không hợp lệ.");
        }

        if (StompCommand.SEND.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            // Clients must never publish directly to broker /topic/** channels (prevents forged notifications/chats)
            if (destination == null || destination.startsWith("/topic")) {
                log.warn("Từ chối client STOMP SEND trực tiếp tới broker destination: {}", destination);
                throw new AccessDeniedException("Không được phép gửi trực tiếp tới kênh broadcast.");
            }
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            Principal user = accessor.getUser();
            String destination = accessor.getDestination();
            if (!(user instanceof UsernamePasswordAuthenticationToken auth)
                    || !(auth.getPrincipal() instanceof UserPrincipal principal)
                    || destination == null) {
                throw new AccessDeniedException("Từ chối đăng ký kênh WebSocket: Thiếu thông tin xác thực hoặc đích kênh.");
            }
            validateSubscriptionAccess(principal.getId(), destination);
        }

        return message;
    }

    private void validateSubscriptionAccess(String userIdStr, String destination) {
        if (destination.contains("*") || destination.contains("..")) {
            throw new AccessDeniedException("Không được phép sử dụng ký tự đại diện (wildcard) khi đăng ký kênh WebSocket.");
        }

        UUID userId;
        try {
            userId = UUID.fromString(userIdStr);
        } catch (IllegalArgumentException e) {
            throw new AccessDeniedException("ID người dùng không hợp lệ.");
        }

        Matcher mNotif = NOTIF_PATTERN.matcher(destination);
        if (mNotif.matches()) {
            if (!userIdStr.equalsIgnoreCase(mNotif.group(1))) {
                throw new AccessDeniedException("Không được phép lắng nghe kênh thông báo của người dùng khác.");
            }
            return;
        }

        Matcher mWs = WORKSPACE_PATTERN.matcher(destination);
        if (mWs.matches()) {
            UUID wsId = parseUuidOrDeny(mWs.group(1));
            if (!securityService.hasPermission(wsId, userId, "WORKSPACE_VIEW")) {
                throw new AccessDeniedException("Không có quyền truy cập kênh Workspace này.");
            }
            return;
        }

        Matcher mProj = PROJECT_PATTERN.matcher(destination);
        if (mProj.matches()) {
            UUID projId = parseUuidOrDeny(mProj.group(1));
            if (!securityService.hasProjectRoleForUser(projId, userId, "VIEWER")) {
                throw new AccessDeniedException("Không có quyền truy cập kênh Dự án này.");
            }
            return;
        }

        Matcher mChat = CHAT_PATTERN.matcher(destination);
        if (mChat.matches()) {
            String targetType = mChat.group(1).toLowerCase();
            UUID targetId = parseUuidOrDeny(mChat.group(2));
            if ("workspace".equals(targetType)) {
                if (!securityService.hasPermission(targetId, userId, "WORKSPACE_VIEW")) {
                    throw new AccessDeniedException("Không có quyền truy cập phòng chat Workspace này.");
                }
            } else {
                if (!securityService.hasProjectRoleForUser(targetId, userId, "VIEWER")) {
                    throw new AccessDeniedException("Không có quyền truy cập phòng chat Dự án này.");
                }
            }
            return;
        }

        // Fail-closed: deny any unknown/unrecognized topic subscription
        throw new AccessDeniedException("Kênh WebSocket không được phép đăng ký: " + destination);
    }

    private UUID parseUuidOrDeny(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw new AccessDeniedException("Định dạng UUID kênh WebSocket không hợp lệ.");
        }
    }
}
