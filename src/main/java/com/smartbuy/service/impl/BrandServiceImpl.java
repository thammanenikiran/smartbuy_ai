package com.smartbuy.service.impl;

import com.smartbuy.dto.request.BrandRequest;
import com.smartbuy.dto.response.BrandResponse;
import com.smartbuy.entity.Brand;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.BrandRepository;
import com.smartbuy.service.BrandService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class BrandServiceImpl implements BrandService {

    private final BrandRepository brandRepository;

    public BrandServiceImpl(BrandRepository brandRepository) {
        this.brandRepository = brandRepository;
    }

    private String generateSlug(String name) {
        return name.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s-]", "")
                .replaceAll("\\s+", "-");
    }

    @Override
    @Transactional
    @CacheEvict(value = {"brands", "trendingProducts", "similarProducts"}, allEntries = true)
    public BrandResponse createBrand(BrandRequest request) {
        String slug = generateSlug(request.getName());
        if (brandRepository.existsBySlug(slug)) {
            throw new DuplicateResourceException("Brand already exists with slug: " + slug);
        }

        Brand brand = new Brand(request.getName().trim(), slug, request.getDescription(), request.getLogoUrl());
        return BrandResponse.fromEntity(brandRepository.save(brand));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable("brands")
    public List<BrandResponse> getAllActiveBrands() {
        return brandRepository.findByActiveTrue()
                .stream()
                .map(BrandResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BrandResponse getBrandById(Long id) {
        return brandRepository.findById(id)
                .map(BrandResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with ID: " + id));
    }
}
