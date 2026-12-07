package com.smartbuy.dto.response;

import com.smartbuy.entity.User;
import java.time.LocalDateTime;

public record UserProfileResponse(
        Long id,
        String fullName,
        String email,
        String phoneNumber,
        String role,
        boolean phoneVerified,
        boolean emailVerified,
        boolean active,
        LocalDateTime createdAt
) {
    public UserProfileResponse(
            Long id,
            String fullName,
            String email,
            String phoneNumber,
            String role,
            boolean phoneVerified,
            boolean active,
            LocalDateTime createdAt) {
        this(id, fullName, email, phoneNumber, role, phoneVerified, false, active, createdAt);
    }

    public static UserProfileResponse fromEntity(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getRole().name(),
                user.isPhoneVerified(),
                user.isEmailVerified(),
                user.isActive(),
                user.getCreatedAt()
        );
    }
}
