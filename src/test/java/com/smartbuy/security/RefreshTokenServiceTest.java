package com.smartbuy.security;

import com.smartbuy.entity.RefreshToken;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;
    private User testUser;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(refreshTokenRepository, 604800000L);
        testUser = new User();
        testUser.setEmail("user@example.com");
        testUser.setRole(Role.CUSTOMER);
        testUser.setActive(true);
    }

    @Test
    @DisplayName("Create refresh token saves hashed token and returns raw token")
    void testCreateRefreshToken() {
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(i -> i.getArgument(0));

        String rawToken = refreshTokenService.createRefreshToken(testUser);

        assertNotNull(rawToken);
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertEquals(refreshTokenService.hashToken(rawToken), saved.getTokenHash());
        assertFalse(saved.isRevoked());
        assertTrue(saved.getExpiryDate().isAfter(Instant.now()));
    }

    @Test
    @DisplayName("Rotate refresh token revokes old token and issues new token")
    void testRotateRefreshTokenSuccess() {
        String oldRawToken = "valid-old-token-xyz";
        String oldHash = refreshTokenService.hashToken(oldRawToken);

        RefreshToken existing = new RefreshToken();
        existing.setUser(testUser);
        existing.setTokenHash(oldHash);
        existing.setExpiryDate(Instant.now().plusSeconds(3600));
        existing.setRevoked(false);

        when(refreshTokenRepository.findByTokenHash(oldHash)).thenReturn(Optional.of(existing));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(i -> i.getArgument(0));

        RefreshTokenService.RefreshTokenResult result = refreshTokenService.rotateRefreshToken(oldRawToken);

        assertNotNull(result);
        assertEquals(testUser, result.user());
        assertNotNull(result.newRawRefreshToken());
        assertNotEquals(oldRawToken, result.newRawRefreshToken());
        assertTrue(existing.isRevoked());
        assertNotNull(existing.getReplacedByTokenHash());
    }

    @Test
    @DisplayName("Reuse of already rotated token revokes all user sessions")
    void testReuseDetection() {
        String compromisedToken = "stolen-old-token";
        String compromisedHash = refreshTokenService.hashToken(compromisedToken);

        RefreshToken existing = new RefreshToken();
        existing.setUser(testUser);
        existing.setTokenHash(compromisedHash);
        existing.setExpiryDate(Instant.now().plusSeconds(3600));
        existing.setRevoked(true);
        existing.setReplacedByTokenHash("already-replaced-hash");

        when(refreshTokenRepository.findByTokenHash(compromisedHash)).thenReturn(Optional.of(existing));

        assertThrows(InvalidOperationException.class, () -> refreshTokenService.rotateRefreshToken(compromisedToken));
        verify(refreshTokenRepository).revokeAllByUser(testUser);
    }
}
