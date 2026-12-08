package com.smartbuy.repository;

import com.smartbuy.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdWithLock(@Param("id") Long id);

    Optional<Product> findByIdAndArchivedFalse(Long id);

    Optional<Product> findBySku(String sku);

    boolean existsBySku(String sku);

    boolean existsByNameIgnoreCaseAndBrandIdAndArchivedFalse(String name, Long brandId);

    boolean existsByNameIgnoreCaseAndBrandIsNullAndArchivedFalse(String name);

    @Override
    @EntityGraph(attributePaths = {"category", "brand"})
    Optional<Product> findById(Long id);

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category LEFT JOIN FETCH p.brand WHERE p.archived = false AND p.active = true")
    List<Product> findAvailableCatalogProducts();

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("SELECT p FROM Product p WHERE p.id IN :ids")
    List<Product> findAllWithDetailsByIdIn(@Param("ids") Collection<Long> ids);

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("""
        SELECT p FROM Product p
        WHERE p.archived = false AND p.active = true
        AND (:categoryId IS NULL OR p.category.id = :categoryId OR p.category.id IN (SELECT c.id FROM Category c WHERE c.parentCategory.id = :categoryId))
        AND (:brandId IS NULL OR p.brand.id = :brandId)
        AND (:minPrice IS NULL OR p.price >= :minPrice)
        AND (:maxPrice IS NULL OR p.price <= :maxPrice)
        AND (:minRating IS NULL OR p.averageRating >= :minRating)
        AND (:inStockOnly = false OR (p.stockQuantity - p.reservedStock) > 0)
    """)
    Page<Product> filterProducts(
            @Param("categoryId") Long categoryId,
            @Param("brandId") Long brandId,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("minRating") Double minRating,
            @Param("inStockOnly") boolean inStockOnly,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("""
        SELECT p FROM Product p
        WHERE p.archived = false AND p.active = true
        AND (
            LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%'))
            OR LOWER(p.description) LIKE LOWER(CONCAT('%', :query, '%'))
            OR LOWER(p.tags) LIKE LOWER(CONCAT('%', :query, '%'))
            OR LOWER(p.category.name) LIKE LOWER(CONCAT('%', :query, '%'))
            OR (p.brand IS NOT NULL AND LOWER(p.brand.name) LIKE LOWER(CONCAT('%', :query, '%')))
        )
    """)
    Page<Product> searchProducts(@Param("query") String query, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("""
        SELECT p FROM Product p
        WHERE (:archived IS NULL OR p.archived = :archived)
        AND (:active IS NULL OR p.active = :active)
        AND (:categoryId IS NULL OR p.category.id = :categoryId)
        AND (:brandId IS NULL OR p.brand.id = :brandId)
        AND (:query IS NULL OR :query = '' OR LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :query, '%')))
    """)
    Page<Product> findAdminProducts(
            @Param("archived") Boolean archived,
            @Param("active") Boolean active,
            @Param("categoryId") Long categoryId,
            @Param("brandId") Long brandId,
            @Param("query") String query,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("SELECT p FROM Product p WHERE p.archived = false AND p.active = true AND (p.stockQuantity - p.reservedStock) > 0 ORDER BY p.reviewCount DESC, p.averageRating DESC")
    List<Product> findTrendingProducts(Pageable pageable);

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("SELECT p FROM Product p WHERE p.archived = false AND p.active = true AND p.category.id = :categoryId AND p.id <> :excludeProductId")
    List<Product> findRelatedProducts(@Param("categoryId") Long categoryId, @Param("excludeProductId") Long excludeProductId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("SELECT p FROM Product p WHERE p.archived = false AND (p.stockQuantity - p.reservedStock) <= :threshold")
    List<Product> findLowStockProducts(@Param("threshold") int threshold, Pageable pageable);
}
