package com.smartbuy.service;

import com.smartbuy.dto.request.CategoryRequest;
import com.smartbuy.dto.response.CategoryResponse;

import java.util.List;

public interface CategoryService {

    CategoryResponse createCategory(CategoryRequest request);

    CategoryResponse updateCategory(Long id, CategoryRequest request);

    List<CategoryResponse> getAllActiveCategories();

    CategoryResponse getCategoryById(Long id);
}
