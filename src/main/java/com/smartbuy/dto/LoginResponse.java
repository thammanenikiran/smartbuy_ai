package com.smartbuy.dto;

public record LoginResponse(
        Long userId,
        String fullName,
        String email,
        String role,
        String token,
        String tokenType,
        long expiresIn,
        String refreshToken
) {
    public LoginResponse(
            Long userId,
            String fullName,
            String email,
            String role,
            String token,
            String tokenType,
            long expiresIn) {
        this(userId, fullName, email, role, token, tokenType, expiresIn, null);
    }
}
