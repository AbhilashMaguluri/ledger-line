package com.ledgerline.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTest {

    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static final long EXPIRATION_MS = 3600000;

    private JwtTokenProvider tokenProvider;

    @BeforeEach
    void setUp() {
        tokenProvider = new JwtTokenProvider(SECRET, EXPIRATION_MS);
    }

    @Test
    void generateToken_andValidate_success() {
        UUID userId = UUID.randomUUID();
        String token = tokenProvider.generateToken(userId, "user@ledgerline.com", "ROLE_USER");

        assertNotNull(token);
        assertTrue(tokenProvider.validateToken(token));
        assertEquals("user@ledgerline.com", tokenProvider.getUsernameFromToken(token));
        assertEquals(userId, tokenProvider.getUserIdFromToken(token));
        assertEquals("ROLE_USER", tokenProvider.getRoleFromToken(token));
    }

    @Test
    void validateToken_tamperedSignature_returnsFalse() {
        UUID userId = UUID.randomUUID();
        String token = tokenProvider.generateToken(userId, "user@ledgerline.com", "ROLE_USER");
        String tamperedToken = token.substring(0, token.length() - 5) + "abcde";

        assertFalse(tokenProvider.validateToken(tamperedToken));
    }

    @Test
    void validateToken_invalidToken_returnsFalse() {
        assertFalse(tokenProvider.validateToken("not-a-valid-token"));
        assertFalse(tokenProvider.validateToken(""));
    }

    @Test
    void validateToken_expiredToken_returnsFalse() {
        JwtTokenProvider expiredProvider = new JwtTokenProvider(SECRET, -1000);
        String token = expiredProvider.generateToken(UUID.randomUUID(), "expired@ledgerline.com", "ROLE_USER");

        assertFalse(tokenProvider.validateToken(token));
    }
}

