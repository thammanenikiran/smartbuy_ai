package com.smartbuy.dto.response;

import com.smartbuy.entity.User;
import java.time.LocalDateTime;

public record CustomerAdminResponse(
        Long id,
        String fullName,
        String email,
        String phoneNumber,
        String role,
        boolean phoneVerified,
        boolean emailVerified,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static CustomerAdminResponse fromEntity(User user) {
        return new CustomerAdminResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getRole().name(),
                user.isPhoneVerified(),
                user.isEmailVerified(),
                user.isActive(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
