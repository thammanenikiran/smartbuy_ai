package com.smartbuy.security;

import com.smartbuy.entity.RefreshToken;
import com.smartbuy.entity.User;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.RefreshTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final long refreshExpirationMillis;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${app.jwt.refresh-expiration:604800000}") long refreshExpirationMillis) { // 7 days default
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshExpirationMillis = refreshExpirationMillis;
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    @Transactional
    public String createRefreshToken(User user) {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = hashToken(rawToken);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(tokenHash);
        refreshToken.setExpiryDate(Instant.now().plusMillis(refreshExpirationMillis));
        refreshToken.setRevoked(false);

        refreshTokenRepository.save(refreshToken);
        return rawToken;
    }

    @Transactional
    public RefreshTokenResult rotateRefreshToken(String rawRefreshToken) {
        String tokenHash = hashToken(rawRefreshToken);

        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new InvalidOperationException("Invalid refresh token"));

        // Token reuse detection
        if (token.isRevoked()) {
            if (token.getReplacedByTokenHash() != null) {
                // The token was already rotated and is being used again - revoke all tokens for this user!
                refreshTokenRepository.revokeAllByUser(token.getUser());
                throw new InvalidOperationException("Compromised refresh token reuse detected. All sessions revoked.");
            }
            throw new InvalidOperationException("Refresh token has been revoked");
        }

        if (token.getExpiryDate().isBefore(Instant.now())) {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
            throw new InvalidOperationException("Refresh token has expired");
        }

        // Generate new token
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String newRawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String newTokenHash = hashToken(newRawToken);

        // Mark old token as revoked and replaced
        token.setRevoked(true);
        token.setReplacedByTokenHash(newTokenHash);
        refreshTokenRepository.save(token);

        // Save new token
        RefreshToken newToken = new RefreshToken();
        newToken.setUser(token.getUser());
        newToken.setTokenHash(newTokenHash);
        newToken.setExpiryDate(Instant.now().plusMillis(refreshExpirationMillis));
        newToken.setRevoked(false);
        refreshTokenRepository.save(newToken);

        return new RefreshTokenResult(token.getUser(), newRawToken);
    }

    @Transactional
    public void revokeRefreshToken(String rawRefreshToken) {
        String tokenHash = hashToken(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    @Transactional
    public void revokeAllUserTokens(User user) {
        refreshTokenRepository.revokeAllByUser(user);
    }

    public record RefreshTokenResult(User user, String newRawRefreshToken) {
    }
}
