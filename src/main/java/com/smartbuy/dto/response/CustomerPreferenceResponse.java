package com.smartbuy.dto.response;

import com.smartbuy.entity.CustomerPreference;

import java.time.LocalDateTime;

public record CustomerPreferenceResponse(
        Long id,
        String preferredCategories,
        String preferredBrands,
        boolean emailNotifications,
        boolean smsNotifications,
        boolean promotionalNotifications,
        LocalDateTime updatedAt
) {
    public static CustomerPreferenceResponse fromEntity(CustomerPreference preference) {
        return new CustomerPreferenceResponse(
                preference.getId(),
                preference.getPreferredCategories(),
                preference.getPreferredBrands(),
                preference.isEmailNotifications(),
                preference.isSmsNotifications(),
                preference.isPromotionalNotifications(),
                preference.getUpdatedAt()
        );
    }
}
