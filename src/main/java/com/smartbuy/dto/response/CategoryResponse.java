package com.smartbuy.dto.response;

import com.smartbuy.entity.Category;

public record CategoryResponse(
        Long id,
        String name,
        String slug,
        String description,
        Long parentCategoryId,
        String parentCategoryName,
        String imageUrl,
        boolean active
) {
    public CategoryResponse(
            Long id,
            String name,
            String slug,
            String description,
            Long parentCategoryId,
            String parentCategoryName,
            boolean active) {
        this(id, name, slug, description, parentCategoryId, parentCategoryName, null, active);
    }

    public static CategoryResponse fromEntity(Category c) {
        return new CategoryResponse(
                c.getId(),
                c.getName(),
                c.getSlug(),
                c.getDescription(),
                c.getParentCategory() != null ? c.getParentCategory().getId() : null,
                c.getParentCategory() != null ? c.getParentCategory().getName() : null,
                c.getImageUrl(),
                c.isActive()
        );
    }
}
