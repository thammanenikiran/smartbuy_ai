package com.smartbuy.dto.response;

import com.smartbuy.entity.Review;

import java.time.LocalDateTime;

public record ReviewResponse(
        Long id,
        Long productId,
        String customerName,
        int rating,
        String comment,
        boolean verifiedPurchase,
        LocalDateTime createdAt
) {
    public static ReviewResponse fromEntity(Review r) {
        return new ReviewResponse(
                r.getId(),
                r.getProduct().getId(),
                r.getUser().getFullName(),
                r.getRating(),
                r.getComment(),
                r.isVerifiedPurchase(),
                r.getCreatedAt()
        );
    }
}
