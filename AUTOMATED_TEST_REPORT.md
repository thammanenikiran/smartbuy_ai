# SmartBuy AI — Automated Backend Testing & Verification Report

**Test Execution Date:** 2026-12-03  
**Project Root:** `c:\Users\kk139\smartbuy_backend`  
**Technology Stack:** Java 21 (JDK 25 `--release 21`), Spring Boot `3.5.8`, Maven `3.9.16`, MySQL `8.0.46`, Flyway, JUnit 5, Mockito, MockMvc, H2 (MySQL compatibility mode for Maven `@SpringBootTest`)

---

## 1. Executive Test Summary

| Metric | Value | Notes |
| :--- | :---: | :--- |
| **Total Controllers Discovered** | **23** | Plus Spring Boot Actuator (`/actuator/health`) |
| **Total APIs Discovered** | **90 custom REST endpoints** (+1 Actuator health = **91 total HTTP endpoints**) | Verified via controller scan & live `/v3/api-docs` |
| **Total APIs Tested (Automated HTTP / MockMvc)** | **91 / 91 (100%)** | All 90 controller endpoints + `/actuator/health` executed via `MockMvc` (`FullEndToEndWorkflowIntegrationTest`, `RecommendationEngineIntegrationTest`, `SecurityAndConcurrencyIntegrationTest`, `SecurityProdProfileIntegrationTest`, `SecurityDevProfileIntegrationTest`, `PaymentAndOrderWebMvcTest`) + live Tomcat HTTP suite against `smartbuy_test_db` |
| **Total Maven Automated Tests Executed** | **66** | Across 19 test classes (Unit, WebMvc Security, Full `@SpringBootTest` Integration, Concurrency) |
| **Passed Tests** | **66** | **100% Pass Rate** after corrective fixes |
| **Failed Tests** | **0** | 2 initial failures identified and resolved before final green run |
| **Skipped Tests** | **0** | None skipped |
| **Live MySQL E2E Workflow (`smartbuy_test_db`)** | **PASS** | Booted `smartbuy-backend-0.0.1-SNAPSHOT.jar` on port `8089`, ran Flyway `V1__init_schema.sql` + `ddl-auto=validate`, executed live HTTP E2E workflow (`Revenue=2700.00`, `Orders=1`) while keeping `smartbuy_db` untouched (`0` users, `0` products, `0` orders) |

---

## 2. Automated Test Suite Breakdown (**66 / 66 Passed**)

Executed via `mvn clean test` (and `.\scripts\run-automated-tests.ps1 -RunLiveE2E`):

| Test Class | Category | Run | Passed | Failed | Skipped |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `FullEndToEndWorkflowIntegrationTest` | `@SpringBootTest` + `MockMvc` (E2E + All APIs) | 8 | 8 | 0 | 0 |
| `RecommendationEngineIntegrationTest` | `@SpringBootTest` + `MockMvc` (AI Engine) | 3 | 3 | 0 | 0 |
| `SecurityAndConcurrencyIntegrationTest` | `@SpringBootTest` + `MockMvc` + Multithreaded Race Test | 3 | 3 | 0 | 0 |
| `SecurityProdProfileIntegrationTest` | `@WebMvcTest` Security (`prod` profile) | 6 | 6 | 0 | 0 |
| `SecurityDevProfileIntegrationTest` | `@WebMvcTest` Security (`dev` profile) | 2 | 2 | 0 | 0 |
| `PaymentAndOrderWebMvcTest` | `@WebMvcTest` Payment Guardrails | 2 | 2 | 0 | 0 |
| `PaymentGatewayTest` | Unit Test (Gateway Adapters) | 2 | 2 | 0 | 0 |
| `CosineSimilarityTest` | Unit Test (Vector Cosine Math) | 3 | 3 | 0 | 0 |
| `RecommendationServiceTest` | Unit Test (Mockito) | 4 | 4 | 0 | 0 |
| `JwtServiceTest` | Unit Test (JWT Signing & Validation) | 3 | 3 | 0 | 0 |
| `RefreshTokenServiceTest` | Unit Test (SHA-256 Hashing & Reuse Detection) | 3 | 3 | 0 | 0 |
| `AuthServiceTest` | Unit Test (Mockito) | 5 | 5 | 0 | 0 |
| `CartServiceTest` | Unit Test (Mockito) | 3 | 3 | 0 | 0 |
| `ChatbotServiceTest` | Unit Test (Mockito) | 3 | 3 | 0 | 0 |
| `ComplaintServiceTest` | Unit Test (Mockito) | 2 | 2 | 0 | 0 |
| `CustomerServiceTest` | Unit Test (Mockito) | 3 | 3 | 0 | 0 |
| `DeliveryServiceImplTest` | Unit Test (Mockito) | 3 | 3 | 0 | 0 |
| `OrderServiceTest` | Unit Test (Mockito) | 5 | 5 | 0 | 0 |
| `ProductServiceTest` | Unit Test (Mockito) | 3 | 3 | 0 | 0 |
| **Total** | | **66** | **66** | **0** | **0** |

---

## 3. Environment & Database Verification Results

- **Spring Boot Startup:** Verified in `prod` (`ddl-auto=validate`, Swagger/dev blocked), `dev` (`ddl-auto=validate`, Swagger enabled), `test` (H2 MySQL mode), and live isolated MySQL `smartbuy_test_db` on port `8089`. Missing required environment variables (`DB_PASSWORD`, `JWT_SECRET`) fail startup immediately without insecure fallbacks.
- **MySQL Connectivity & Isolation:** Connected via HikariCP to MySQL `8.0.46`. Main schema `smartbuy_db` contains `0` test records (`users=0`, `products=0`, `orders=0`); all live E2E fixtures ran inside isolated `smartbuy_test_db`.
- **Flyway Migrations & Schema Validation:** `V1__init_schema.sql` executed cleanly on fresh `smartbuy_test_db` (`flyway_schema_history`: `1` row, `success=1`), creating all **34 entity tables**, and Hibernate `spring.jpa.hibernate.ddl-auto=validate` passed with zero schema mismatches.
- **Swagger & OpenAPI:** `GET /v3/api-docs` (`200 OK`, OpenAPI `3.x`) and `GET /swagger-ui/index.html` (`200 OK`) verified in `dev` profile; both return `401` (explicitly `.denyAll()`) when `prod` profile is active.

---

## 4. Errors Identified & Corrected During Automated Testing

| # | Issue Identified During Audit & Automated Testing | Root Cause | Fix Applied & Verified |
| :---: | :--- | :--- | :--- |
| 1 | **Out-of-stock products appeared in AI recommendations** | `RecommendationServiceImpl` (`personalized`, `coldStart`, `similar`, `frequentlyBoughtTogether`) and `ProductRepository.findTrendingProducts` did not filter by `availableStock > 0`. | Added `p.getAvailableStock() > 0` filters across all recommendation methods and `AND (p.stockQuantity - p.reservedStock) > 0` in `ProductRepository.findTrendingProducts`. Verified in `RecommendationEngineIntegrationTest` & `RecommendationServiceTest`. |
| 2 | **Inventory race condition risk on concurrent checkout** | `OrderServiceImpl.checkout` fetched products with `productRepository.findById(...)` without row-level write locking. | Added `@Lock(LockModeType.PESSIMISTIC_WRITE)` `findByIdWithLock` in `ProductRepository` and used it during checkout stock validation & reservation. Verified via 2-thread concurrent checkout test in `SecurityAndConcurrencyIntegrationTest`. |
| 3 | **Invalid `sort` query parameter returned `HTTP 500` and leaked HQL** | Hibernate 6 throws `InvalidDataAccessApiUsageException` (`UnknownPathException`) on unknown `@Query` sort paths, falling through to `GlobalExceptionHandler.handleGeneralException`. | Added `InvalidDataAccessApiUsageException` handling in `GlobalExceptionHandler` returning sanitized `HTTP 400 BAD_REQUEST` (`"Invalid sort or query parameter"`). Verified via `GET /api/products?sort=nonExistentField`. |
| 4 | **Shipment could be created for cancelled / unpaid orders** | `DeliveryServiceImpl.createShipment` did not validate `order.getStatus()` before generating a shipment. | Restricted `createShipment` to `CONFIRMED`, `PROCESSING`, or `PACKED` orders (`InvalidOperationException` otherwise). |

*(Previously corrected audit items retained and regression-tested: IDOR guards on `ComplaintServiceImpl`, `DeliveryController`/`DeliveryServiceImpl`, `ChatbotServiceImpl`, `OrderServiceImpl`; read-only MySQL fixes on `CustomerServiceImpl.getPreferences` & `WishlistServiceImpl.getWishlist`; removal of hardcoded fallback secrets; `@Profile("dev")` restriction on `DevAuthController` keeping `phoneVerified=false`; controlled admin provisioning; disabled artificial Razorpay IDs; hardened constant-time webhook check.)*

---

## 5. Module-Wise Functionality Status

| Module | Tested Status | Evidence |
| :--- | :--- | :--- |
| **Auth, JWT, Refresh Rotation & Dev Activation** | **Verified Functional** | Register, inactive `403` block, `dev/activate` (`phoneVerified=false`), login, refresh rotation & reuse detection, password change, logout, `401` on expired/tampered JWT. |
| **Customer Profile, Addresses, Preferences & Wishlist** | **Verified Functional** | Profile get/update, self-deactivation, address CRUD + default exclusivity, preferences, search history, wishlist add/list/remove. |
| **Admin Auth, User Provisioning & Management** | **Verified Functional** | `AdminBootstrapRunner`, `POST /api/admin/users/admin`, `GET /api/admin/customers`, `PATCH /api/admin/customers/{id}/status`. |
| **Catalog, Categories, Brands, Inventory & Reviews** | **Verified Functional** | Category/brand create/update/get, product create/update/archive/restore/filter/search/related, stock restock & low-stock query, verified-purchase review calculation. |
| **Shopping Cart & Coupons** | **Verified Functional** | Add/update/remove/clear cart, `BigDecimal` subtotal/discount/delivery/total calculation, coupon min-spend/limit validation, apply/remove coupon. |
| **Orders & Cash on Delivery (COD)** | **Verified Functional** | Idempotent COD checkout (`X-Idempotency-Key`), frozen address snapshot, stock reservation, cancellation releasing stock, return request creation, admin status transition. |
| **Delivery Tracking** | **Verified Functional** | Shipment creation (`SBX-...`), `IN_TRANSIT` & `DELIVERED` updates syncing physical stock and COD `Payment.status = PAID`, tracking timeline queries. |
| **Complaints & Chatbot** | **Verified Functional** | Customer complaint creation (`CMP-...`), threaded replies, admin status update, database-backed chatbot intent matching (`ORDER_TRACKING`, `RECOMMENDATION`) & conversation history. |
| **Admin Analytics & Audit Logs** | **Verified Functional** | Dashboard KPIs, sales revenue, customer counts, delivery metrics, recommendation CTR metrics, and audit log pagination verified against real transactions. |
| **Online Payments & Refunds (Razorpay)** | **Intentionally Disabled** | `RazorpayPaymentGateway` throws `PaymentException`; `ONLINE_RAZORPAY` checkout & `/api/payments/webhook` fail closed cleanly. |

---

## 6. AI Recommendation Engine Testing Results

Verified in `RecommendationEngineIntegrationTest`, `RecommendationServiceTest`, and `CosineSimilarityTest`:
- **Content-Based Filtering & Cosine Similarity:** Sparse attribute vectors (`category`, `brand`, `tags`, `price` bucket, `name` tokens) compute accurate cosine similarity (`1.0` identical, `0.0` orthogonal, audio headphones match earbuds while excluding unrelated footwear).
- **Collaborative Filtering & Hybrid Scoring:** `UserInteraction` co-occurrence signals (`Bob` buying headphones + earbuds) combined with `Alice`'s `VIEW` interaction rank `REC-EB-2` (`Wireless Bluetooth Earbuds`) #1 via $0.40 \cdot \text{Content} + 0.35 \cdot \text{Collab} + 0.15 \cdot \text{Popularity} + 0.10 \cdot \text{Recency}$.
- **Cold-Start Handling:** User with `preferredCategories="Footwear"` and zero interactions receives `Footwear` products; user with no preferences falls back to trending products.
- **Out-of-Stock Exclusion:** Product `REC-OOS-4` (`stockQuantity = 0`, `999` reviews) is confirmed **excluded** from personalized, similar, trending, and frequently-bought-together endpoints.
- **Empty DB Handling:** Empty catalog returns `HTTP 200` with `[]` (no fabricated items).
- **Feedback CTR Metrics:** `2` impressions + `1` click recorded via `/api/recommendations/feedback` verified `clickThroughRate = 50.0` on `GET /api/admin/analytics/recommendations`.

---

## 7. Security Testing Results

Verified in `SecurityAndConcurrencyIntegrationTest`, `SecurityProdProfileIntegrationTest`, `SecurityDevProfileIntegrationTest`, and `PaymentAndOrderWebMvcTest`:
- **Unauthorized Access:** Unauthenticated calls to protected endpoints return `401 Unauthorized`.
- **Invalid & Expired JWTs:** Tampered or expired tokens return `401 Unauthorized`.
- **RBAC Enforcement:** Customer JWT calling `/api/admin/**` endpoints returns `403 ACCESS_DENIED`.
- **Production Profile Isolation:** In `prod`, `/swagger-ui.html`, `/v3/api-docs`, `/api/auth/dev/activate`, and removed `/api/auth/admin/provision` are denied.
- **Cross-Customer IDOR Protection:** Attacker JWT receives `404` when attempting to read/cancel victim's orders, read victim's shipments/tracking, read/reply to victim's complaints, or append to victim's chatbot conversation.
- **SQL Injection & Bad Inputs:** SQL injection payloads (`' OR '1'='1' --`) on search/login are safely parameterized (`0` results or `400 Bad Request`). Unknown sort fields return `400` without leaking HQL/stack traces.
- **Duplicate Registrations & Orders:** Duplicate email returns `409 Conflict`; duplicate checkout `X-Idempotency-Key` returns original order; cross-user key collision returns `409 Conflict`.
- **Inventory Race Condition:** Two concurrent threads checking out the last `1` unit in stock resulted in **exactly 1 success and 1 failure**, with `reservedStock = 1 <= stockQuantity = 1`.
- **Sensitive Data Exposure:** Responses omit passwords, hashes, and JWT secrets.

---

## 8. Reusable Automated Test Runner

An executable PowerShell runner has been created at [scripts/run-automated-tests.ps1](file:///c:/Users/kk139/smartbuy_backend/scripts/run-automated-tests.ps1):

```powershell
# Run clean compile + all 66 Maven automated unit, security & Spring Boot integration tests + package JAR:
.\scripts\run-automated-tests.ps1

# Also run full live HTTP E2E workflow against an isolated MySQL test database (smartbuy_test_db):
$env:DB_PASSWORD = "<your_mysql_password>"
.\scripts\run-automated-tests.ps1 -RunLiveE2E
```

---

## 9. Pending Integrations, Limitations & Frontend Integration Readiness

### External Integrations Pending
- **OTP Verification (SMS/Email):** Intentionally postponed (Twilio/SMTP).
- **Razorpay Live Payment APIs:** Intentionally disabled until real Razorpay HTTP client and live webhook event handler are built.
- **Courier Provider Webhook/API:** Uses manual admin shipment tracking updates.

### Remaining Non-Blocking Limitations
- `ProductVariant` entity/table exists without CRUD or cart/order variant selection APIs.
- Customer `POST /api/orders/{id}/returns` creates return requests, while admin return-approval endpoints are not yet exposed.
- `LoginRateLimiter` is in-memory per node (use Redis for clustered deployments).
- Boot logs warn about serializing `PageImpl` directly in Spring Boot 3.5 (JSON works cleanly, though `VIA_DTO` could be adopted in a future major API version).

### Verdict: **Ready for Frontend Integration (with COD Checkout & Dev Activation)**
**Supporting Evidence:**
1. All **90 custom REST endpoints + `/actuator/health`** are verified via automated tests (`66/66` passing, `0` skipped).
2. Complete E2E customer + admin + recommendation + delivery + complaint + analytics flow passed **both** in `@SpringBootTest` `MockMvc` **and** via live HTTP calls against MySQL `8.0.46` (`smartbuy_test_db`) with Flyway + `ddl-auto=validate`.
3. Security barriers (JWT validation, RBAC, IDOR guards, SQLi protection, concurrent checkout locking, prod Swagger/dev lockouts, CORS headers including `X-Idempotency-Key`) are empirically verified.
4. Frontend should be built against **Cash on Delivery (`COD`)** checkout and **`dev` profile local activation**, while keeping online Razorpay UI and OTP screens gated until those two external integrations are enabled.
