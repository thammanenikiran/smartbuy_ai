package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ProductCreateRequest;
import com.smartbuy.dto.request.ProductUpdateRequest;
import com.smartbuy.dto.request.StockUpdateRequest;
import com.smartbuy.dto.response.ProductDetailResponse;
import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.ProductService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Service
public class ProductServiceImpl implements ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductServiceImpl.class);

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final InventoryMovementRepository inventoryMovementRepository;
    private final BrowsingHistoryRepository browsingHistoryRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    private UserInteractionRepository userInteractionRepository;

    public ProductServiceImpl(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            BrandRepository brandRepository,
            InventoryMovementRepository inventoryMovementRepository,
            BrowsingHistoryRepository browsingHistoryRepository,
            UserRepository userRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.brandRepository = brandRepository;
        this.inventoryMovementRepository = inventoryMovementRepository;
        this.browsingHistoryRepository = browsingHistoryRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public ProductDetailResponse createProduct(ProductCreateRequest request) {
        String sku = request.getSku().trim().toUpperCase(Locale.ROOT);
        if (productRepository.existsBySku(sku)) {
            throw new DuplicateResourceException("Product with SKU already exists: " + sku);
        }

        String normalizedName = request.getName().trim();
        boolean duplicateName = request.getBrandId() != null
                ? productRepository.existsByNameIgnoreCaseAndBrandIdAndArchivedFalse(normalizedName, request.getBrandId())
                : productRepository.existsByNameIgnoreCaseAndBrandIsNullAndArchivedFalse(normalizedName);
        if (duplicateName) {
            throw new DuplicateResourceException("Product already exists for brand with name: " + normalizedName);
        }

        Category category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with ID: " + request.getCategoryId()));

        Brand brand = null;
        if (request.getBrandId() != null) {
            brand = brandRepository.findById(request.getBrandId())
                    .orElseThrow(() -> new ResourceNotFoundException("Brand not found with ID: " + request.getBrandId()));
        }

        Product product = new Product();
        product.setSku(sku);
        product.setName(normalizedName);
        product.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        product.setCategory(category);
        product.setBrand(brand);
        product.setPrice(request.getPrice());
        product.setDiscountPercentage(request.getDiscountPercentage() != null ? request.getDiscountPercentage() : BigDecimal.ZERO);
        product.setStockQuantity(request.getInitialStock());
        product.setReservedStock(0);
        product.setActive(request.getActive() == null || Boolean.TRUE.equals(request.getActive()));
        product.setArchived(false);
        product.setTags(request.getTags());
        product.setAttributesJson(request.getAttributesJson());

        if (request.getImageUrls() != null) {
            int order = 0;
            for (String url : request.getImageUrls()) {
                if (url != null && !url.isBlank()) {
                    ProductImage img = new ProductImage(product, url.trim(), order == 0, order);
                    product.getImages().add(img);
                    order++;
                }
            }
        }

        Product saved = productRepository.save(product);

        if (request.getInitialStock() > 0) {
            inventoryMovementRepository.save(new InventoryMovement(
                    saved,
                    request.getInitialStock(),
                    InventoryMovement.MovementType.RESTOCK,
                    "INITIAL_STOCK",
                    "Initial product stock",
                    "SYSTEM"
            ));
        }

        return ProductDetailResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public ProductDetailResponse updateProduct(Long id, ProductUpdateRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + id));

        Category category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with ID: " + request.getCategoryId()));

        Brand brand = null;
        if (request.getBrandId() != null) {
            brand = brandRepository.findById(request.getBrandId())
                    .orElseThrow(() -> new ResourceNotFoundException("Brand not found with ID: " + request.getBrandId()));
        }

        product.setName(request.getName().trim());
        product.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        product.setCategory(category);
        product.setBrand(brand);
        product.setPrice(request.getPrice());
        product.setDiscountPercentage(request.getDiscountPercentage() != null ? request.getDiscountPercentage() : BigDecimal.ZERO);
        if (request.getActive() != null) {
            product.setActive(request.getActive());
        }
        product.setTags(request.getTags());
        product.setAttributesJson(request.getAttributesJson());

        if (request.getImageUrls() != null) {
            product.getImages().clear();
            int order = 0;
            for (String url : request.getImageUrls()) {
                if (url != null && !url.isBlank()) {
                    ProductImage img = new ProductImage(product, url.trim(), order == 0, order);
                    product.getImages().add(img);
                    order++;
                }
            }
        }

        return ProductDetailResponse.fromEntity(productRepository.save(product));
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public void archiveProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + id));
        product.setArchived(true);
        product.setActive(false);
        productRepository.save(product);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public void restoreProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + id));
        product.setArchived(false);
        product.setActive(true);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public ProductDetailResponse getProductById(Long id, String currentUserEmail) {
        Product product = productRepository.findByIdAndArchivedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + id));

        if (currentUserEmail != null && !currentUserEmail.isBlank()) {
            userRepository.findByEmail(currentUserEmail.trim().toLowerCase(Locale.ROOT))
                    .ifPresent(user -> {
                        browsingHistoryRepository.save(new BrowsingHistory(user, product));
                        if (userInteractionRepository != null) {
                            boolean recentlyViewed = userInteractionRepository
                                    .existsByUserAndProductAndInteractionTypeAndTimestampAfter(
                                            user,
                                            product,
                                            UserInteraction.InteractionType.VIEW,
                                            Instant.now().minus(60, ChronoUnit.SECONDS)
                                    );
                            if (!recentlyViewed) {
                                userInteractionRepository.save(new UserInteraction(
                                        user,
                                        product,
                                        UserInteraction.InteractionType.VIEW,
                                        "product_details"
                                ));
                            }
                        }
                    });
        }

        return ProductDetailResponse.fromEntity(product);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductResponse> filterProducts(
            Long categoryId,
            Long brandId,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Double minRating,
            boolean inStockOnly,
            Pageable pageable) {

        return productRepository.filterProducts(categoryId, brandId, minPrice, maxPrice, minRating, inStockOnly, pageable)
                .map(ProductResponse::fromEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductResponse> searchProducts(String query, Pageable pageable) {
        if (query == null || query.trim().isBlank()) {
            return filterProducts(null, null, null, null, null, false, pageable);
        }
        return productRepository.searchProducts(query.trim(), pageable)
                .map(ProductResponse::fromEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductResponse> getAdminProducts(
            Boolean archived,
            Boolean active,
            Long categoryId,
            Long brandId,
            String query,
            Pageable pageable) {
        String normalizedQuery = (query == null || query.isBlank()) ? null : query.trim();
        return productRepository.findAdminProducts(archived, active, categoryId, brandId, normalizedQuery, pageable)
                .map(ProductResponse::fromEntity);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "trendingProducts", key = "'catalog_' + #limit")
    public List<ProductResponse> getTrendingProducts(int limit) {
        return productRepository.findTrendingProducts(PageRequest.of(0, Math.min(limit, 50)))
                .stream()
                .map(ProductResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductResponse> getRelatedProducts(Long productId, int limit) {
        Product product = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        if (product.getCategory() == null) {
            return List.of();
        }

        return productRepository.findRelatedProducts(product.getCategory().getId(), productId, PageRequest.of(0, Math.min(limit, 20)))
                .stream()
                .map(ProductResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public ProductResponse updateStock(Long productId, StockUpdateRequest request, String actorEmail) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> {
                    recordInventoryFailure("product_not_found");
                    log.warn("Inventory update failed: product not found [productId={}]", productId);
                    return new ResourceNotFoundException("Product not found with ID: " + productId);
                });

        int newStock = product.getStockQuantity() + request.getQuantityChange();
        if (newStock < 0) {
            recordInventoryFailure("negative_stock");
            log.warn("Inventory update failed: negative stock rejected [productId={}, currentStock={}, change={}]",
                    productId, product.getStockQuantity(), request.getQuantityChange());
            throw new InvalidOperationException("Insufficient stock. Resulting stock cannot be negative (current: "
                    + product.getStockQuantity() + ", change: " + request.getQuantityChange() + ")");
        }

        product.setStockQuantity(newStock);
        Product saved = productRepository.save(product);
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.inventory.update.success").increment();
        }
        log.info("Inventory updated [productId={}, newStock={}, change={}]",
                productId, newStock, request.getQuantityChange());

        InventoryMovement.MovementType movementType = request.getQuantityChange() >= 0
                ? InventoryMovement.MovementType.RESTOCK
                : InventoryMovement.MovementType.ADJUSTMENT;

        inventoryMovementRepository.save(new InventoryMovement(
                saved,
                request.getQuantityChange(),
                movementType,
                "MANUAL_ADJUSTMENT",
                request.getReason(),
                actorEmail
        ));

        return ProductResponse.fromEntity(saved);
    }

    private void recordInventoryFailure(String reason) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.inventory.update.failure", "reason", reason).increment();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductResponse> getLowStockProducts(int threshold, Pageable pageable) {
        return productRepository.findLowStockProducts(threshold, pageable)
                .stream()
                .map(ProductResponse::fromEntity)
                .toList();
    }
}
