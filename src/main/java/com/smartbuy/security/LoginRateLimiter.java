package com.smartbuy.security;

import com.smartbuy.exception.RateLimitException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginRateLimiter {

    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_DURATION_SECONDS = 900; // 15 minutes
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final Map<String, AttemptInfo> attempts = new ConcurrentHashMap<>();

    public void checkRateLimit(String key) {
        if (attempts.size() > MAX_TRACKED_KEYS) {
            cleanOldEntries();
        }
        AttemptInfo info = attempts.get(key);
        if (info != null && info.count >= MAX_ATTEMPTS) {
            long remaining = LOCK_DURATION_SECONDS - (Instant.now().getEpochSecond() - info.firstAttemptTimestamp);
            if (remaining > 0) {
                throw new RateLimitException("Too many login attempts. Please try again after " + remaining + " seconds.");
            } else {
                attempts.remove(key);
            }
        }
    }

    public void recordFailedAttempt(String key) {
        if (attempts.size() >= MAX_TRACKED_KEYS) {
            cleanOldEntries();
            if (attempts.size() >= MAX_TRACKED_KEYS) {
                return;
            }
        }
        attempts.compute(key, (k, v) -> {
            long now = Instant.now().getEpochSecond();
            if (v == null || (now - v.firstAttemptTimestamp) > LOCK_DURATION_SECONDS) {
                return new AttemptInfo(1, now);
            } else {
                return new AttemptInfo(v.count + 1, v.firstAttemptTimestamp);
            }
        });
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }

    private void cleanOldEntries() {
        long now = Instant.now().getEpochSecond();
        attempts.entrySet().removeIf(entry -> (now - entry.getValue().firstAttemptTimestamp) > LOCK_DURATION_SECONDS);
    }

    private static class AttemptInfo {
        final int count;
        final long firstAttemptTimestamp;

        AttemptInfo(int count, long firstAttemptTimestamp) {
            this.count = count;
            this.firstAttemptTimestamp = firstAttemptTimestamp;
        }
    }
}
