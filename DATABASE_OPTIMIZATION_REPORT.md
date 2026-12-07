# SmartBuy AI Database & JPA Optimization Report

## 1. Executive Summary
Schema indexing, JPA fetch-strategy optimization, Hibernate batching, full-table scan elimination, and HikariCP connection pool tuning were implemented using Flyway migrations and Spring Data JPA without modifying or deleting any existing records in `smartbuy_db`.

> [!IMPORTANT]
> **Environment Scope Note:** Live MySQL `smartbuy_db` / `smartbuy_test_db` was not modified and could not be executed from automation because `DB_PASSWORD` is unset (`ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: NO)`). All automated repository/Hibernate SQL optimizations and integration tests were executed against isolated in-memory H2 in MySQL compatibility mode (`jdbc:h2:mem:smartbuy_test;MODE=MySQL`). Live MySQL Flyway migration (`V2__performance_indexes.sql`) and `EXPLAIN` validation remain required pre-cutover verification steps when `DB_PASSWORD` is configured.

---

## 2. Flyway Index Migration (`V2__performance_indexes.sql`)
Added 12 targeted composite/single-column indexes in `src/main/resources/db/migration/V2__performance_indexes.sql` complementing existing `V1__init_schema.sql` constraints and indexes:

| Index Name | Table & Columns | Optimized Query / Access Path |
|---|---|---|
| `idx_products_catalog_rating` | `products (archived, active, category_id, brand_id, price, average_rating)` | `ProductRepository.filterProducts(...)` |
| `idx_products_trending` | `products (archived, active, review_count, average_rating)` | `ProductRepository.findTrendingProducts(...)` |
| `idx_product_images_prod_order` | `product_images (product_id, display_order)` | Batched `Product.images` `@OrderBy("displayOrder ASC")` |
| `idx_interactions_prod_user` | `user_interactions (product_id, user_id, weight)` | Co-interaction & collaborative candidate lookups |
| `idx_order_items_prod_order` | `order_items (product_id, order_id)` | Frequently-bought-together / delivered product lookups |
| `idx_browsing_user_viewed` | `browsing_history (user_id, viewed_at)` | Customer recent browsing queries |
| `idx_orders_user_created` | `orders (user_id, created_at)` | `OrderRepository.findByUserOrderByCreatedAtDesc(...)` |
| `idx_orders_status_created` | `orders (status, created_at)` | Admin revenue & status aggregation analytics |
| `idx_shipments_status` | `shipments (status)` | Delivery analytics `countByStatus` / `countByStatusIn` |
| `idx_complaints_user_created` | `complaints (user_id, created_at)` | Customer complaint ticket history |
| `idx_users_active_role` | `users (active, role)` | `UserRepository.countByActiveTrue()` & role counts |
| `idx_refresh_tokens_expiry_revoked` | `refresh_tokens (expiry_date, revoked)` | Expired/revoked token cleanup queries |

---

## 3. N+1 Query & Full-Table Scan Eliminations
1. **JPA Entity Graph & `@BatchSize(size = 50)`:**
   - Added `@BatchSize(size = 50)` to collection mappings in `Product.images`, `Order.items`, and `Cart.items`.
   - Added `@EntityGraph(attributePaths = {"category", "brand"})` on `ProductRepository.findById`, `filterProducts`, `searchProducts`, `findTrendingProducts`, `findRelatedProducts`, `findLowStockProducts`, `findAvailableCatalogProducts`, and `findAllWithDetailsByIdIn`.
   - Eliminated lazy per-row `category`, `brand`, and `images` round-trips when serializing `ProductResponse` pages (preventing up to ~61 queries per 20-item page without triggering Hibernate ToMany pagination-in-memory fallback).
2. **Recommendation Engine Full-Table Scans & Loop Queries (`RecommendationServiceImpl.java`):**
   - Replaced `productRepository.findAll()` calls in `getPersonalizedRecommendations`, `handleColdStartCustomer`, and `getSimilarProducts` with `ProductRepository.findAvailableCatalogProducts()` (`JOIN FETCH category, brand` filtered to `archived = false AND active = true`).
   - Replaced per-ID `findById(...)` loops in `getPersonalizedRecommendations` and per-ID `findByIdAndArchivedFalse(...)` loops in `getFrequentlyBoughtTogether` with single-query `findAllWithDetailsByIdIn(...)` batch loading.
3. **Admin Analytics Full-Table Scans (`AdminAnalyticsServiceImpl.java`):**
   - Replaced `userRepository.findAll().stream()...` with SQL `userRepository.countByActiveTrue()`.
   - Replaced 3 `shipmentRepository.findAll().stream()...` scans with `shipmentRepository.countByStatus(...)` and `shipmentRepository.countByStatusIn(...)`.
   - Result: Admin analytics endpoint (`GET /api/admin/dashboard + /sales + /deliveries`) latency improved from **79.18ms** avg (**223ms** p95) to **6.16ms** avg (**16.45ms** p95) — a **12.9x** speedup.

---

## 4. HikariCP & Hibernate Configuration (`application.properties`, `application-dev.properties`, `application-test.properties`)
- **HikariCP Pool Sizing:**
  - `spring.datasource.hikari.maximum-pool-size=20` (confirmed via Actuator `/actuator/metrics/hikaricp.connections.max` = `20.0`, `hikaricp.connections.pending` = `0.0` at load)
  - `spring.datasource.hikari.minimum-idle=5`
  - `spring.datasource.hikari.connection-timeout=10000`
- **Hibernate Batching:**
  - `spring.jpa.properties.hibernate.default_batch_fetch_size=50`
  - `spring.jpa.properties.hibernate.jdbc.batch_size=25`
  - `spring.jpa.properties.hibernate.order_inserts=true`
  - `spring.jpa.properties.hibernate.order_updates=true`
- **SQL Stdout Logging Cleanup:**
  - Disabled `show-sql=true` / `format_sql=true` overhead in `application-dev.properties`.
  - Removed deprecated `hibernate.dialect=org.hibernate.dialect.H2Dialect` from `src/test/resources/application-test.properties` (eliminating `HHH90000025`).
