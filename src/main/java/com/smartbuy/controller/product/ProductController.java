package com.smartbuy.controller.product;

import com.smartbuy.dto.request.ReviewRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.ProductDetailResponse;
import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.dto.response.ReviewResponse;
import com.smartbuy.recommendation.service.InteractionTrackingService;
import com.smartbuy.service.ProductService;
import com.smartbuy.service.ReviewService;
import io.micrometer.core.instrument.MeterRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Product Catalog", description = "Public Product Catalog, Search, and Reviews")
public class ProductController {

    private final ProductService productService;
    private final ReviewService reviewService;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    private InteractionTrackingService interactionTrackingService;

    public ProductController(ProductService productService, ReviewService reviewService) {
        this.productService = productService;
        this.reviewService = reviewService;
    }

    private void recordCatalogRequest(String endpoint) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.catalog.requests", "endpoint", endpoint).increment();
        }
    }

    @GetMapping
    @Operation(summary = "Browse & Filter Products (Paginated)")
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> getProducts(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Double minRating,
            @RequestParam(defaultValue = "false") boolean inStockOnly,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {

        recordCatalogRequest("list");
        return ResponseEntity.ok(ApiResponse.ok(
                productService.filterProducts(categoryId, brandId, minPrice, maxPrice, minRating, inStockOnly, pageable)
        ));
    }

    @GetMapping("/search")
    @Operation(summary = "Search Products by keyword (Paginated)")
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> searchProducts(
            @RequestParam String query,
            Authentication authentication,
            @PageableDefault(size = 20) Pageable pageable) {
        recordCatalogRequest("search");
        Page<ProductResponse> results = productService.searchProducts(query, pageable);
        if (interactionTrackingService != null && authentication != null && results.hasContent()) {
            interactionTrackingService.recordSearchAndTopMatch(
                    authentication.getName(),
                    query,
                    results.getContent().stream().map(ProductResponse::id).limit(1).toList()
            );
        }
        return ResponseEntity.ok(ApiResponse.ok(results));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Product Details by ID")
    public ResponseEntity<ApiResponse<ProductDetailResponse>> getProductById(
            @PathVariable Long id,
            Authentication authentication) {
        recordCatalogRequest("detail");
        String userEmail = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ApiResponse.ok(productService.getProductById(id, userEmail)));
    }

    @GetMapping("/{id}/related")
    @Operation(summary = "Get Related Products in same category")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getRelatedProducts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "6") int limit) {
        recordCatalogRequest("related");
        return ResponseEntity.ok(ApiResponse.ok(productService.getRelatedProducts(id, limit)));
    }

    @GetMapping("/{id}/reviews")
    @Operation(summary = "Get Customer Reviews for Product (Paginated)")
    public ResponseEntity<ApiResponse<Page<ReviewResponse>>> getProductReviews(
            @PathVariable Long id,
            @PageableDefault(size = 10) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.getProductReviews(id, pageable)));
    }

    @PostMapping("/{id}/reviews")
    @Operation(summary = "Submit a Review for Product")
    public ResponseEntity<ApiResponse<ReviewResponse>> addReview(
            @PathVariable Long id,
            Authentication authentication,
            @Valid @RequestBody ReviewRequest request) {
        ReviewResponse review = reviewService.addReview(authentication.getName(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Review submitted successfully", review));
    }
}
