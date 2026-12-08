package com.smartbuy.catalog;

import com.smartbuy.dto.request.ProductCreateRequest;
import com.smartbuy.dto.response.ProductDetailResponse;
import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.Brand;
import com.smartbuy.entity.Category;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.BrandRepository;
import com.smartbuy.repository.CategoryRepository;
import com.smartbuy.service.ProductImageStorageService;
import com.smartbuy.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CatalogWorkflowEnhancementTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Test
    void imageStorageValidatesMagicBytesAndDeduplicatesSha256(@TempDir Path tempDir) {
        ProductImageStorageService storage = new ProductImageStorageService(tempDir.toString());

        byte[] minimalPng = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        MockMultipartFile file1 = new MockMultipartFile("file", "photo1.png", "image/png", minimalPng);
        MockMultipartFile file2 = new MockMultipartFile("file", "photo2.png", "image/png", minimalPng);

        ProductImageStorageService.StoredImageResult r1 = storage.storeProductImage(file1);
        ProductImageStorageService.StoredImageResult r2 = storage.storeProductImage(file2);

        assertEquals(r1.filename(), r2.filename());
        assertEquals(r1.url(), r2.url());
        assertTrue(r1.url().startsWith("/uploads/products/"));

        MockMultipartFile fakeImage = new MockMultipartFile(
                "file", "bad.png", "image/png", "<html>not really png</html>".getBytes()
        );
        assertThrows(InvalidOperationException.class, () -> storage.storeProductImage(fakeImage));
    }

    @Test
    void draftProductCreationDuplicatePreventionAndAdminVisibility() {
        Category category = categoryRepository.save(new Category("Test Draft Category", "test-draft-cat", "desc", null));
        Brand brand = brandRepository.save(new Brand("TestDraftBrand", "test-draft-brand", "desc", null));

        ProductCreateRequest req = new ProductCreateRequest();
        req.setSku("DRAFT-UNIQUE-001");
        req.setName("Draft Verified Test Device");
        req.setDescription("Imported pending approval");
        req.setCategoryId(category.getId());
        req.setBrandId(brand.getId());
        req.setPrice(new BigDecimal("19999.00"));
        req.setInitialStock(0);
        req.setActive(false);
        req.setImageUrls(List.of("/uploads/products/sample.jpg"));

        ProductDetailResponse created = productService.createProduct(req);
        assertFalse(created.active());
        assertEquals(0, created.stockQuantity());

        Page<ProductResponse> publicPage = productService.filterProducts(
                category.getId(), brand.getId(), null, null, null, false, PageRequest.of(0, 20)
        );
        assertTrue(publicPage.getContent().stream().noneMatch(p -> "DRAFT-UNIQUE-001".equals(p.sku())));

        Page<ProductResponse> adminPage = productService.getAdminProducts(
                false, null, category.getId(), brand.getId(), null, PageRequest.of(0, 20)
        );
        assertTrue(adminPage.getContent().stream().anyMatch(p -> "DRAFT-UNIQUE-001".equals(p.sku())));

        // Reject duplicate SKU
        assertThrows(DuplicateResourceException.class, () -> productService.createProduct(req));

        // Reject duplicate Name + Brand even with different SKU
        ProductCreateRequest dupNameReq = new ProductCreateRequest();
        dupNameReq.setSku("DRAFT-UNIQUE-002");
        dupNameReq.setName("  draft verified test device  ");
        dupNameReq.setCategoryId(category.getId());
        dupNameReq.setBrandId(brand.getId());
        dupNameReq.setPrice(new BigDecimal("19999.00"));
        dupNameReq.setActive(false);
        assertThrows(DuplicateResourceException.class, () -> productService.createProduct(dupNameReq));
    }

    @Test
    void filteringByParentCategoryIncludesChildSubcategoryProducts() {
        Category parent = categoryRepository.save(new Category("Fashion Parent", "fashion-parent-test", "parent", null));
        Category child = categoryRepository.save(new Category("Shirts Subcat", "shirts-subcat-test", "child", parent));
        Brand brand = brandRepository.save(new Brand("TestShirtBrand", "test-shirt-brand", "desc", null));

        ProductCreateRequest req = new ProductCreateRequest();
        req.setSku("PARENT-VIS-001");
        req.setName("Cotton Formal Shirt");
        req.setCategoryId(child.getId());
        req.setBrandId(brand.getId());
        req.setPrice(new BigDecimal("1499.00"));
        req.setInitialStock(10);
        req.setActive(true);
        productService.createProduct(req);

        Page<ProductResponse> parentFiltered = productService.filterProducts(
                parent.getId(), null, null, null, null, false, PageRequest.of(0, 20)
        );
        assertTrue(parentFiltered.getContent().stream().anyMatch(p -> "PARENT-VIS-001".equals(p.sku())));
    }
}
