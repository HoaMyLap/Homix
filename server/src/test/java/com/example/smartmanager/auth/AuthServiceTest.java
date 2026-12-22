package com.example.smartmanager.auth;

import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private TokenBlacklistService tokenBlacklistService;

    @InjectMocks
    private AuthService authService;

    private RegisterRequest registerRequest;
    private LoginRequest loginRequest;
    private UserEntity userEntity;

    @BeforeEach
    void setUp() {
        registerRequest = new RegisterRequest();
        registerRequest.setEmail("testuser@example.com");
        registerRequest.setPassword("password123");
        registerRequest.setFullname("Test User");

        loginRequest = new LoginRequest();
        loginRequest.setEmail("testuser@example.com");
        loginRequest.setPassword("password123");

        userEntity = new UserEntity();
        userEntity.setId(UUID.randomUUID());
        userEntity.setEmail("testuser@example.com");
        userEntity.setPasswordHash("hashed_password");
        userEntity.setFullname("Test User");
        userEntity.setSystemRole("USER");
    }

    @Test
    void register_Success() {
        when(userRepository.existsByEmailIgnoreCase("testuser@example.com")).thenReturn(false);
        when(userRepository.existsByEmail("testuser@example.com")).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed_password");
        when(userRepository.save(any(UserEntity.class))).thenReturn(userEntity);

        UserEntity createdUser = authService.register(registerRequest);

        assertNotNull(createdUser);
        assertEquals("testuser@example.com", createdUser.getEmail());
        assertEquals("USER", createdUser.getSystemRole());
        verify(userRepository, times(1)).save(any(UserEntity.class));
    }

    @Test
    void register_ThrowsException_WhenEmailExists() {
        when(userRepository.existsByEmailIgnoreCase("testuser@example.com")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> {
            authService.register(registerRequest);
        });
    }

    @Test
    void register_NeverAutoGrantsAdminRole_OnPublicRegistration() {
        RegisterRequest req = new RegisterRequest();
        req.setEmail("Hoamyngothi@gmail.com");
        req.setPassword("password123");
        req.setFullname("Unverified User");

        when(userRepository.existsByEmailIgnoreCase("hoamyngothi@gmail.com")).thenReturn(false);
        when(userRepository.existsByEmail("hoamyngothi@gmail.com")).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed_password");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserEntity createdUser = authService.register(req);

        assertNotNull(createdUser);
        assertEquals("hoamyngothi@gmail.com", createdUser.getEmail());
        assertEquals("USER", createdUser.getSystemRole());
        assertEquals("FREE", createdUser.getSubscriptionPlan());
    }

    @Test
    void login_Success() {
        when(userRepository.findByEmailIgnoreCase("testuser@example.com")).thenReturn(Optional.of(userEntity));
        when(passwordEncoder.matches("password123", "hashed_password")).thenReturn(true);
        when(tokenProvider.generateToken("testuser@example.com")).thenReturn("mocked_jwt_token");

        AuthResponse response = authService.login(loginRequest);

        assertNotNull(response);
        assertEquals("mocked_jwt_token", response.getToken());
        assertEquals("testuser@example.com", response.getEmail());
    }

    @Test
    void logout_BlacklistsOnlyValidTokenWithRemainingTtl() {
        String authHeader = "Bearer mocked_jwt_token";
        when(tokenProvider.validateToken("mocked_jwt_token")).thenReturn(true);
        when(tokenProvider.getRemainingExpirationMs("mocked_jwt_token")).thenReturn(3600000L);

        authService.logout(authHeader);

        verify(tokenBlacklistService, times(1)).blacklistToken("mocked_jwt_token", 3600000L);
    }

    @Test
    void logout_IgnoresInvalidToken() {
        when(tokenProvider.validateToken("garbage_token")).thenReturn(false);

        authService.logout("Bearer garbage_token");

        verify(tokenBlacklistService, never()).blacklistToken(anyString(), anyLong());
    }
}
