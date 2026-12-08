package com.smartbuy.controller.admin;

import com.smartbuy.dto.request.*;
import com.smartbuy.dto.response.*;
import com.smartbuy.service.BrandService;
import com.smartbuy.service.CategoryService;
import com.smartbuy.service.ProductImageStorageService;
import com.smartbuy.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Product & Inventory", description = "Administrator Product Catalog and Inventory Management APIs")
public class AdminProductController {

    private final ProductService productService;
    private final CategoryService categoryService;
    private final BrandService brandService;

    @Autowired(required = false)
    private ProductImageStorageService imageStorageService;

    public AdminProductController(
            ProductService productService,
            CategoryService categoryService,
            BrandService brandService) {
        this.productService = productService;
        this.categoryService = categoryService;
        this.brandService = brandService;
    }

    @GetMapping("/products")
    @Operation(summary = "List all catalog products including drafts and archived items")
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> getAdminProducts(
            @RequestParam(required = false) Boolean archived,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String query,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(
                productService.getAdminProducts(archived, active, categoryId, brandId, query, pageable)
        ));
    }

    @PostMapping(value = "/images/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload verified product or category image to persistent storage")
    public ResponseEntity<ApiResponse<ProductImageStorageService.StoredImageResult>> uploadProductImage(
            @RequestParam("file") MultipartFile file) {
        if (imageStorageService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(false, "Image storage service is unavailable", null));
        }
        ProductImageStorageService.StoredImageResult stored = imageStorageService.storeProductImage(file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Image uploaded successfully", stored));
    }

    @PostMapping("/products")
    @Operation(summary = "Create a new product")
    public ResponseEntity<ApiResponse<ProductDetailResponse>> createProduct(
            @Valid @RequestBody ProductCreateRequest request) {
        ProductDetailResponse created = productService.createProduct(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Product created successfully", created));
    }

    @PutMapping("/products/{id}")
    @Operation(summary = "Update an existing product")
    public ResponseEntity<ApiResponse<ProductDetailResponse>> updateProduct(
            @PathVariable Long id,
            @Valid @RequestBody ProductUpdateRequest request) {
        ProductDetailResponse updated = productService.updateProduct(id, request);
        return ResponseEntity.ok(ApiResponse.ok("Product updated successfully", updated));
    }

    @DeleteMapping("/products/{id}")
    @Operation(summary = "Archive a product (Soft Delete)")
    public ResponseEntity<ApiResponse<Void>> archiveProduct(@PathVariable Long id) {
        productService.archiveProduct(id);
        return ResponseEntity.ok(ApiResponse.ok("Product archived successfully", null));
    }

    @PostMapping("/products/{id}/restore")
    @Operation(summary = "Restore an archived product")
    public ResponseEntity<ApiResponse<Void>> restoreProduct(@PathVariable Long id) {
        productService.restoreProduct(id);
        return ResponseEntity.ok(ApiResponse.ok("Product restored successfully", null));
    }

    @PostMapping("/categories")
    @Operation(summary = "Create product category")
    public ResponseEntity<ApiResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody CategoryRequest request) {
        CategoryResponse category = categoryService.createCategory(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Category created successfully", category));
    }

    @PutMapping("/categories/{id}")
    @Operation(summary = "Update product category")
    public ResponseEntity<ApiResponse<CategoryResponse>> updateCategory(
            @PathVariable Long id,
            @Valid @RequestBody CategoryRequest request) {
        CategoryResponse category = categoryService.updateCategory(id, request);
        return ResponseEntity.ok(ApiResponse.ok("Category updated successfully", category));
    }

    @PostMapping("/brands")
    @Operation(summary = "Create product brand")
    public ResponseEntity<ApiResponse<BrandResponse>> createBrand(
            @Valid @RequestBody BrandRequest request) {
        BrandResponse brand = brandService.createBrand(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Brand created successfully", brand));
    }

    @GetMapping("/inventory")
    @Operation(summary = "View low-stock products")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getLowStock(
            @RequestParam(defaultValue = "10") int threshold,
            @PageableDefault(size = 50) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(productService.getLowStockProducts(threshold, pageable)));
    }

    @PatchMapping("/inventory/{id}")
    @Operation(summary = "Update stock quantity and record inventory movement")
    public ResponseEntity<ApiResponse<ProductResponse>> updateStock(
            @PathVariable Long id,
            Authentication auth,
            @Valid @RequestBody StockUpdateRequest request) {
        ProductResponse updated = productService.updateStock(id, request, auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Stock updated successfully", updated));
    }
}
