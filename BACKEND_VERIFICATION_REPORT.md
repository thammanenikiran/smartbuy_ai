# SmartBuy AI — Backend Audit & Verification Report

**Verification Date:** 2026-12-03  
**Project Root:** `c:\Users\kk139\smartbuy_backend`  
**Stack:** Java 21 (JDK 25 `--release 21`), Spring Boot `3.5.8`, Maven `3.9.16`, MySQL `8.0.46` (`smartbuy_db`), Flyway

> [!IMPORTANT]
> **Honesty & Verification Scope:** This report distinguishes verified compilation, unit/WebMvc MockMvc tests, and live MySQL runtime checks. Online Razorpay payments and OTP verification remain disabled/postponed, and the system is **not** production-ready for online card/UPI payments or automated user onboarding until those external integrations and clustered scaling concerns are implemented.

---

## 1. Corrective Issues Fixed (All 20 Action Items Applied & Verified)

1. **Removed All Hardcoded Fallback Secrets:** Removed fallback values for `DB_PASSWORD`, `JWT_SECRET`, `ADMIN_PROVISION_SECRET`, and `DEV_ACTIVATION_KEY` from [application.properties](file:///c:/Users/kk139/smartbuy_backend/src/main/resources/application.properties), [AuthService.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/AuthService.java), and [docker-compose.yml](file:///c:/Users/kk139/smartbuy_backend/docker-compose.yml). Verified empirically that booting without `DB_PASSWORD`/`JWT_SECRET` fails immediately (`HAS_EXITED=True`).
2. **Environment Templates Updated:** Updated [.env.example](file:///c:/Users/kk139/smartbuy_backend/.env.example) with safe placeholders and explicit required variable guidance.
3. **Restricted Dev Activation Exclusively to `dev` Profile:** Extracted `POST /api/auth/dev/activate` into `@Profile("dev")` [DevAuthController.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/controller/DevAuthController.java), gated by constant-time `DEV_ACTIVATION_KEY` comparison and `SecurityConfig` profile rules (explicitly `.denyAll()` outside `dev`).
4. **Prevented Fake Verification Flags:** `DevAuthController` sets `user.setActive(true)` only and leaves `phoneVerified = false` (OTP verification remains postponed).
5. **Replaced Public Admin Provisioning:** Removed public `POST /api/auth/admin/provision` and `AdminProvisionRequest`. Implemented:
   - [AdminBootstrapRunner.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/config/AdminBootstrapRunner.java) (creates initial admin on startup only when `ADMIN_BOOTSTRAP_EMAIL` & `ADMIN_BOOTSTRAP_PASSWORD` are supplied and `countByRole(ADMIN) == 0`).
   - [AdminUserController.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/controller/admin/AdminUserController.java) (`POST /api/admin/users/admin`, `@PreAuthorize("hasRole('ADMIN')")`, audited in `audit_logs`).
6. **Disabled Fake Razorpay Order/Refund IDs:** Updated [RazorpayPaymentGateway.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/integration/payment/RazorpayPaymentGateway.java) to remove synthetic UUID order/refund generation and fail explicitly with `PaymentException` (`isOnlinePaymentsEnabled() == false`) until genuine Razorpay HTTP API integration is built.
7. **Disabled Online Payments While Supporting COD:** Updated [OrderServiceImpl.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/impl/OrderServiceImpl.java) to reject `ONLINE_RAZORPAY`/`RAZORPAY` checkout with `PaymentException` while preserving end-to-end `COD` checkout, delivery payment sync, and refunds.
8. **Hardened Payment Webhook Verification:** Updated [PaymentServiceImpl.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/impl/PaymentServiceImpl.java) to fail closed when Razorpay integration is disabled and use constant-time `MessageDigest.isEqual` for HMAC-SHA256 signature verification.
9. **Aligned Flyway Schema & Safe Migration Strategy:** Updated [V1__init_schema.sql](file:///c:/Users/kk139/smartbuy_backend/src/main/resources/db/migration/V1__init_schema.sql) so `DATETIME(6)` and `ENUM(...)` match Hibernate 6 / MySQL `8.0.46` exactly. Enabled Flyway (`spring.flyway.enabled=true`, `baseline-on-migrate=true`, `baseline-version=0`), preserving existing data and adding `flyway_schema_history`.
10. **Enabled `ddl-auto=validate`:** Enabled `spring.jpa.hibernate.ddl-auto=validate` across [application.properties](file:///c:/Users/kk139/smartbuy_backend/src/main/resources/application.properties), [application-dev.properties](file:///c:/Users/kk139/smartbuy_backend/src/main/resources/application-dev.properties), and [application-prod.properties](file:///c:/Users/kk139/smartbuy_backend/src/main/resources/application-prod.properties), verified at runtime against `smartbuy_db`.
11. **Blocked Swagger & Dev Endpoints in Production:** Annotated [OpenApiConfig.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/config/OpenApiConfig.java) with `@Profile("!prod")`, kept `springdoc.*.enabled=false` in `application-prod.properties`, and enforced `.denyAll()` on `/swagger-ui/**`, `/v3/api-docs/**`, and `/api/auth/dev/**` when `prod` profile is active.
12. **Audited Controller RBAC & Resource Ownership:** Added class-level `@PreAuthorize("hasRole('ADMIN')")` to all 7 `/api/admin/**` controllers; fixed chatbot cross-user `conversationId` IDOR in [ChatbotServiceImpl.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/impl/ChatbotServiceImpl.java) (alongside complaint & shipment IDOR fixes). Removed empty leftover `org/example/Main.java`.
13. **Reconciled Recommendation Engine Documentation:** Updated [RECOMMENDATION_ENGINE.md](file:///c:/Users/kk139/smartbuy_backend/docs/RECOMMENDATION_ENGINE.md) to match `RecommendationScoringConfig` (`0.40*Content + 0.35*Collab + 0.15*Popularity + 0.10*Recency`) and `UserInteraction.InteractionType` weights (`VIEW=1.0`, `SEARCH=1.5`, `REC_IMPRESSION=0.1`, `REC_CLICK=2.0`, `WISHLIST=3.0`, `REVIEW=3.0`, `CART=4.0`, `PURCHASE=5.0`).
14. **Synchronized API Docs & Postman Collection:** Updated [API_DOCUMENTATION.md](file:///c:/Users/kk139/smartbuy_backend/docs/API_DOCUMENTATION.md), [SmartBuy_AI_API.postman_collection.json](file:///c:/Users/kk139/smartbuy_backend/docs/SmartBuy_AI_API.postman_collection.json), and [SmartBuy_AI_Env.postman_environment.json](file:///c:/Users/kk139/smartbuy_backend/docs/SmartBuy_AI_Env.postman_environment.json) to match actual controller paths and DTO fields (`fullName`, `token`, `finalPayableAmount`, `/api/customers/me`, `/api/cart/coupon`, `/api/orders/{id}/tracking`, `/api/admin/dashboard`).
15. **Updated Status & README Docs:** Reconciled [README.md](file:///c:/Users/kk139/smartbuy_backend/README.md), [KNOWN_LIMITATIONS.md](file:///c:/Users/kk139/smartbuy_backend/docs/KNOWN_LIMITATIONS.md), and [IMPLEMENTATION_STATUS.md](file:///c:/Users/kk139/smartbuy_backend/docs/IMPLEMENTATION_STATUS.md).

---

## 2. Actual Compilation & Automated Test Results (**51/51 Passed**)

Executed via `mvn clean test` (`209` main Java files + `16` test Java files):

| Test Suite Class | Type | Tests | Passed | Failures / Errors | Verified Behavior |
| :--- | :--- | :---: | :---: | :---: | :--- |
| `PaymentAndOrderWebMvcTest` | WebMvc + Security | 2 | 2 | 0 | Online Razorpay checkout rejected (`400 PAYMENT_ERROR`), disabled webhook rejected |
| `PaymentGatewayTest` | Unit | 2 | 2 | 0 | Razorpay `initiatePayment` & `processRefund` throw `PaymentException`; COD works |
| `SecurityDevProfileIntegrationTest` | WebMvc + Security (`dev`) | 2 | 2 | 0 | `/api/auth/dev/activate` works in `dev`, preserves `phoneVerified=false`, rejects bad key (`403`) |
| `SecurityProdProfileIntegrationTest` | WebMvc + Security (`prod`) | 6 | 6 | 0 | Blocks `/api/auth/dev/activate`, Swagger/OpenAPI, removed `/api/auth/admin/provision`; enforces `ROLE_ADMIN` & JWT |
| `CosineSimilarityTest` | Unit | 3 | 3 | 0 | Identical, orthogonal, overlapping vector cosine calculation |
| `RecommendationServiceTest` | Unit (Mockito) | 3 | 3 | 0 | Similar products, cold-start fallback, interacted profile with null `createdAt` guard |
| `JwtServiceTest` | Unit | 3 | 3 | 0 | Token generation, claims extraction, inactive/mismatched validation |
| `RefreshTokenServiceTest` | Unit (Mockito) | 3 | 3 | 0 | SHA-256 token hashing, rotation, compromised token reuse detection |
| `AuthServiceTest` | Unit (Mockito) | 5 | 5 | 0 | Register, duplicate email, inactive 403, active login, admin creation by admin |
| `CartServiceTest` | Unit (Mockito) | 3 | 3 | 0 | Add item pricing, stock limits, percentage coupon calculation |
| `ChatbotServiceTest` | Unit (Mockito) | 3 | 3 | 0 | Recommendation/order intents, cross-user conversation ID rejection |
| `ComplaintServiceTest` | Unit (Mockito) | 2 | 2 | 0 | Complaint creation, customer message IDOR rejection |
| `CustomerServiceTest` | Unit (Mockito) | 3 | 3 | 0 | Profile fetch, first address default, foreign address delete guard |
| `DeliveryServiceImplTest` | Unit (Mockito) | 3 | 3 | 0 | Shipment IDOR rejection, admin read access, COD delivery stock & payment sync |
| `OrderServiceTest` | Unit (Mockito) | 5 | 5 | 0 | COD checkout, state validator, cancel release, invalid payment method, idempotency conflict |
| `ProductServiceTest` | Unit (Mockito) | 3 | 3 | 0 | Product creation, duplicate SKU conflict, negative stock adjustment guard |
| **Total** | | **51** | **51** | **0** | **0 Failed, 0 Errored, 0 Skipped** |

---

## 3. Live MySQL, Flyway & Profile Boot Verification Results

- **Flyway Schema History (`smartbuy_db.flyway_schema_history`):**
  - Rank `1`: Version `0` — `<< Flyway Baseline >>` (`success = 1`)
  - Rank `2`: Version `1` — `V1__init_schema.sql` (`success = 1`)
- **Missing Secrets Boot Check:** Booting without `DB_PASSWORD`/`JWT_SECRET` exited immediately (`HAS_EXITED=True`).
- **`prod` Profile Live Boot (`Started SmartBuyApplication in 7.268 seconds`, `ddl-auto=validate` PASS):**
  - `GET /actuator/health` -> `200 {"status":"UP"}`
  - `GET /api/v1/health` -> `200 {"application":"SmartBuy AI","status":"RUNNING"}`
  - `GET /swagger-ui.html` -> `401` (blocked)
  - `GET /v3/api-docs` -> `401` (blocked)
  - `POST /api/auth/dev/activate` -> `401` (blocked)
  - `POST /api/auth/admin/provision` -> `401` (removed)
  - `POST /api/payments/webhook` -> `400` (`PAYMENT_ERROR`)
- **`dev` Profile Live Boot (`ddl-auto=validate` PASS):**
  - `GET /swagger-ui/index.html` -> `200`
  - `GET /v3/api-docs` -> `200` (73,360-byte OpenAPI JSON)
  - `POST /api/auth/dev/activate` (invalid key) -> `403`

---

## 4. Pending Functionality (Not Yet Production-Ready)

1. **Online Payments & Refunds (Razorpay):** Disabled in code until genuine Razorpay HTTP Orders/Refunds integration and live webhook event state updates are implemented. (`COD` is functional.)
2. **OTP Verification (SMS/Email):** Intentionally postponed; production customer registration remains blocked without an external verification provider.
3. **Product Variants (`ProductVariant`):** Entity and `product_variants` table exist, but repository, CRUD APIs, and cart/order variant selection are pending.
4. **Admin Return Request Workflow:** Customer `POST /api/orders/{id}/returns` exists; admin approval/refund endpoints for `ReturnRequest` are pending.
5. **High-Concurrency Inventory Locking & Distributed Rate Limiting:** `OrderServiceImpl` does not yet use `PESSIMISTIC_WRITE` row locks; `LoginRateLimiter` uses single-node in-memory storage.
6. **Full End-to-End Live MySQL `@SpringBootTest` Suite:** Current integration tests use `@WebMvcTest` (`MockMvc` + Spring Security filter chain); live DB CRUD is verified via manual boot + Flyway/Hibernate validation.

---

## 5. Exact Windows PowerShell Commands to Start the Backend

### Option A: Development Profile (`dev` — enables Swagger UI & `/api/auth/dev/activate`)
```powershell
cd C:\Users\kk139\smartbuy_backend

$env:SPRING_PROFILES_ACTIVE = "dev"
$env:DB_HOST = "localhost"
$env:DB_PORT = "3306"
$env:DB_NAME = "smartbuy_db"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your_mysql_password>"
$env:JWT_SECRET = [Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Minimum 0 -Maximum 256 }) -as [byte[]])
$env:DEV_ACTIVATION_KEY = "<your_dev_activation_key>"

# Optional: bootstrap initial admin if no ADMIN exists in DB
$env:ADMIN_BOOTSTRAP_EMAIL = "admin@smartbuy.ai"
$env:ADMIN_BOOTSTRAP_PASSWORD = "<strong_admin_password>"
$env:ADMIN_BOOTSTRAP_PHONE = "9876543210"

& "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" clean test
& "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" package -DskipTests=true
java -jar target\smartbuy-backend-0.0.1-SNAPSHOT.jar
```

### Option B: Production Profile (`prod` — disables Swagger UI & dev endpoints, runs Flyway + `ddl-auto=validate`)
```powershell
cd C:\Users\kk139\smartbuy_backend

$env:SPRING_PROFILES_ACTIVE = "prod"
$env:DB_HOST = "localhost"
$env:DB_PORT = "3306"
$env:DB_NAME = "smartbuy_db"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your_mysql_password>"
$env:JWT_SECRET = "<your_base64_256_bit_jwt_secret>"

java -jar target\smartbuy-backend-0.0.1-SNAPSHOT.jar
```

- **Swagger UI (`dev` only):** `http://localhost:8080/swagger-ui.html`
- **Health Endpoint:** `http://localhost:8080/actuator/health`
