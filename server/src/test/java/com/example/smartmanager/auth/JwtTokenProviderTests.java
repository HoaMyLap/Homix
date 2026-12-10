package com.example.smartmanager.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTests {

    private JwtTokenProvider tokenProvider;

    @BeforeEach
    void setUp() {
        tokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(tokenProvider, "jwtSecret", "homix_smart_manager_secret_key_for_unit_test_256bits_min");
        ReflectionTestUtils.setField(tokenProvider, "jwtExpirationInMs", 86400000L);
        tokenProvider.init();
    }

    @Test
    void testTokenGenerationAndValidation() {
        String email = "test@example.com";
        String token = tokenProvider.generateToken(email);
        
        assertNotNull(token);
        assertTrue(tokenProvider.validateToken(token));
        assertEquals(email, tokenProvider.getEmailFromJWT(token));
    }
}
