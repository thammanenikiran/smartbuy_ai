package com.smartbuy.dto.response;

import com.smartbuy.entity.Brand;

public record BrandResponse(
        Long id,
        String name,
        String slug,
        String description,
        String logoUrl,
        String website,
        boolean active
) {
    public BrandResponse(
            Long id,
            String name,
            String slug,
            String description,
            String logoUrl,
            boolean active) {
        this(id, name, slug, description, logoUrl, null, active);
    }

    public static BrandResponse fromEntity(Brand b) {
        return new BrandResponse(
                b.getId(),
                b.getName(),
                b.getSlug(),
                b.getDescription(),
                b.getLogoUrl(),
                b.getWebsite(),
                b.isActive()
        );
    }
}
