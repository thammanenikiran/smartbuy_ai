package com.smartbuy.dto.response;

import com.smartbuy.entity.Brand;

public record BrandResponse(
        Long id,
        String name,
        String slug,
        String description,
        String logoUrl,
        boolean active
) {
    public static BrandResponse fromEntity(Brand b) {
        return new BrandResponse(
                b.getId(),
                b.getName(),
                b.getSlug(),
                b.getDescription(),
                b.getLogoUrl(),
                b.isActive()
        );
    }
}
