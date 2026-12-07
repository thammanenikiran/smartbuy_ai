package com.smartbuy.dto;

public record RegisterResponse(
        Long userId,
        String message,
        boolean phoneVerified,
        boolean emailVerified,
        boolean active
) {
    public RegisterResponse(Long userId, String message, boolean phoneVerified) {
        this(userId, message, phoneVerified, false, false);
    }
}
