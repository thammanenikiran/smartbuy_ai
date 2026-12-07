package com.smartbuy.security;

import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtService jwtService;
    private User testUser;

    @BeforeEach
    void setUp() {
        // 256-bit base64 secret for testing
        byte[] secretBytes = new byte[32];
        for (int i = 0; i < 32; i++) {
            secretBytes[i] = (byte) (i + 1);
        }
        String testSecret = Base64.getEncoder().encodeToString(secretBytes);
        jwtService = new JwtService(testSecret, 3600000);

        testUser = new User();
        testUser.setEmail("customer@smartbuy.ai");
        testUser.setFullName("Test Customer");
        testUser.setRole(Role.CUSTOMER);
        testUser.setActive(true);
    }

    @Test
    @DisplayName("Generate token should create valid signed JWT with correct claims")
    void testGenerateTokenAndValidate() {
        String token = jwtService.generateToken(testUser);

        assertNotNull(token);
        assertFalse(token.isBlank());
        assertEquals("customer@smartbuy.ai", jwtService.extractEmail(token));
        assertTrue(jwtService.isTokenValid(token, testUser));
    }

    @Test
    @DisplayName("Token validation should fail for inactive user")
    void testTokenValidationFailsWhenInactive() {
        String token = jwtService.generateToken(testUser);
        testUser.setActive(false);

        assertFalse(jwtService.isTokenValid(token, testUser));
    }

    @Test
    @DisplayName("Token validation should fail for mismatched email")
    void testTokenValidationFailsForDifferentUser() {
        String token = jwtService.generateToken(testUser);

        User anotherUser = new User();
        anotherUser.setEmail("other@smartbuy.ai");
        anotherUser.setActive(true);

        assertFalse(jwtService.isTokenValid(token, anotherUser));
    }
}
