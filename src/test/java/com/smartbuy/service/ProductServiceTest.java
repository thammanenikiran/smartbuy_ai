package com.smartbuy.service;

import com.smartbuy.dto.request.ProductCreateRequest;
import com.smartbuy.dto.request.StockUpdateRequest;
import com.smartbuy.dto.response.ProductDetailResponse;
import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.Category;
import com.smartbuy.entity.Product;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.ProductServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private BrandRepository brandRepository;

    @Mock
    private InventoryMovementRepository inventoryMovementRepository;

    @Mock
    private BrowsingHistoryRepository browsingHistoryRepository;

    @Mock
    private UserRepository userRepository;

    private ProductService productService;
    private Category testCategory;

    @BeforeEach
    void setUp() {
        productService = new ProductServiceImpl(
                productRepository,
                categoryRepository,
                brandRepository,
                inventoryMovementRepository,
                browsingHistoryRepository,
                userRepository
        );

        testCategory = new Category("Electronics", "electronics", "Electronic devices", null);
    }

    @Test
    @DisplayName("Create product successfully with valid details")
    void testCreateProductSuccess() {
        ProductCreateRequest request = new ProductCreateRequest();
        request.setSku("PHONE-123");
        request.setName("SmartPhone Pro");
        request.setCategoryId(1L);
        request.setPrice(new BigDecimal("29999.00"));
        request.setInitialStock(50);

        when(productRepository.existsBySku("PHONE-123")).thenReturn(false);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(testCategory));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> {
            Product p = i.getArgument(0);
            return p;
        });

        ProductDetailResponse response = productService.createProduct(request);

        assertNotNull(response);
        assertEquals("PHONE-123", response.sku());
        assertEquals("SmartPhone Pro", response.name());
        assertEquals(50, response.stockQuantity());
        assertTrue(response.inStock());
    }

    @Test
    @DisplayName("Create product with duplicate SKU throws DuplicateResourceException")
    void testCreateProductDuplicateSkuThrows() {
        ProductCreateRequest request = new ProductCreateRequest();
        request.setSku("PHONE-123");
        request.setName("SmartPhone Pro");
        request.setCategoryId(1L);
        request.setPrice(new BigDecimal("29999.00"));

        when(productRepository.existsBySku("PHONE-123")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> productService.createProduct(request));
    }

    @Test
    @DisplayName("Update stock with negative result throws InvalidOperationException")
    void testUpdateStockNegativeThrows() {
        Product product = new Product();
        product.setStockQuantity(5);

        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        StockUpdateRequest request = new StockUpdateRequest();
        request.setQuantityChange(-10);
        request.setReason("Correction");

        assertThrows(InvalidOperationException.class, () -> productService.updateStock(1L, request, "admin@smartbuy.ai"));
    }
}
