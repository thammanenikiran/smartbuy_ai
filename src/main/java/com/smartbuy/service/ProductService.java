package com.smartbuy.service;

import com.smartbuy.dto.request.ProductCreateRequest;
import com.smartbuy.dto.request.ProductUpdateRequest;
import com.smartbuy.dto.request.StockUpdateRequest;
import com.smartbuy.dto.response.ProductDetailResponse;
import com.smartbuy.dto.response.ProductResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface ProductService {

    ProductDetailResponse createProduct(ProductCreateRequest request);

    ProductDetailResponse updateProduct(Long id, ProductUpdateRequest request);

    void archiveProduct(Long id);

    void restoreProduct(Long id);

    ProductDetailResponse getProductById(Long id, String currentUserEmail);

    Page<ProductResponse> filterProducts(
            Long categoryId,
            Long brandId,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Double minRating,
            boolean inStockOnly,
            Pageable pageable
    );

    Page<ProductResponse> searchProducts(String query, Pageable pageable);

    Page<ProductResponse> getAdminProducts(Boolean archived, Boolean active, Long categoryId, Long brandId, String query, Pageable pageable);

    List<ProductResponse> getTrendingProducts(int limit);

    List<ProductResponse> getRelatedProducts(Long productId, int limit);

    ProductResponse updateStock(Long productId, StockUpdateRequest request, String actorEmail);

    List<ProductResponse> getLowStockProducts(int threshold, Pageable pageable);
}
