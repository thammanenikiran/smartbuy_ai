package com.smartbuy.service.impl;

import com.smartbuy.dto.request.CategoryRequest;
import com.smartbuy.dto.response.CategoryResponse;
import com.smartbuy.entity.Category;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.CategoryRepository;
import com.smartbuy.service.CategoryService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryServiceImpl(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    private String generateSlug(String name) {
        return name.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s-]", "")
                .replaceAll("\\s+", "-");
    }

    @Override
    @Transactional
    @CacheEvict(value = {"categories", "trendingProducts", "similarProducts"}, allEntries = true)
    public CategoryResponse createCategory(CategoryRequest request) {
        String normalizedName = request.getName().trim();
        String slug = generateSlug(normalizedName);
        if (categoryRepository.existsBySlug(slug) || categoryRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new DuplicateResourceException("Category already exists: " + normalizedName);
        }

        Category parent = null;
        if (request.getParentCategoryId() != null) {
            parent = categoryRepository.findById(request.getParentCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with ID: " + request.getParentCategoryId()));
        }

        Category category = new Category(normalizedName, slug, request.getDescription(), parent);
        if (request.getImageUrl() != null && !request.getImageUrl().isBlank()) {
            category.setImageUrl(request.getImageUrl().trim());
        }
        return CategoryResponse.fromEntity(categoryRepository.save(category));
    }

    @Override
    @Transactional
    @CacheEvict(value = {"categories", "trendingProducts", "similarProducts"}, allEntries = true)
    public CategoryResponse updateCategory(Long id, CategoryRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with ID: " + id));

        Category parent = null;
        if (request.getParentCategoryId() != null) {
            parent = categoryRepository.findById(request.getParentCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with ID: " + request.getParentCategoryId()));
        }

        category.setName(request.getName().trim());
        category.setDescription(request.getDescription());
        category.setParentCategory(parent);
        if (request.getImageUrl() != null) {
            category.setImageUrl(request.getImageUrl().isBlank() ? null : request.getImageUrl().trim());
        }

        return CategoryResponse.fromEntity(categoryRepository.save(category));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable("categories")
    public List<CategoryResponse> getAllActiveCategories() {
        return categoryRepository.findByActiveTrue()
                .stream()
                .map(CategoryResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryResponse getCategoryById(Long id) {
        return categoryRepository.findById(id)
                .map(CategoryResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with ID: " + id));
    }
}
