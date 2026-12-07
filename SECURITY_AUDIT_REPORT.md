# SmartBuy AI — Security Audit Report

- **Audit Date:** `2026-12-06`
- **Test Sources:**
  - Playwright Full-Stack Security Suite ([04-security.spec.js](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/specs/04-security.spec.js)) — **PASSED** (`8.0s`)
  - Backend JUnit/MockMvc Security Suites (`JwtServiceTest`, `RefreshTokenServiceTest`, `SecurityDevProfileIntegrationTest`, `SecurityProdProfileIntegrationTest`, `SecurityAndConcurrencyIntegrationTest`) — **PASSED** (`19/19` suites in `mvn test`)
  - Source Inspection: [SecurityConfig.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/config/SecurityConfig.java), [AuthService.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/AuthService.java), [OrderServiceImpl.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/service/impl/OrderServiceImpl.java), [ui-state.js](file:///c:/Users/kk139/Smartbuy_frontend/js/ui-state.js), [admin-dashboard.js](file:///c:/Users/kk139/Smartbuy_frontend/js/pages/admin-dashboard.js)

---

## 1. Security Verification Matrix

| Security Control / Threat Vector | Verification Performed | Observed Result | Status |
| :--- | :--- | :--- | :---: |
| **Unauthorized Admin Access (API & UI)** | Unauthenticated requests and `CUSTOMER` JWT requests to `/api/admin/dashboard`, `/api/admin/customers`, `/api/admin/orders`, `/api/admin/analytics/sales`, plus browser navigation to `admin/dashboard.html`. | Backend returned `401 Unauthorized` (unauthenticated) and `403 Forbidden` (`CUSTOMER` role). Admin UI blocked rendering with `Administrator Sign-In Required` / `403 Forbidden` without firing admin APIs. | **PASS** |
| **Invalid & Expired JWT Tokens** | Tampered JWT signature (`eyJhbGci...bad_signature`), expired JWT token in `ApiService`, and double-invalid (`token` + `refreshToken`) session in `01-empty-db-cors-auth.spec.js`. | Backend rejected tampered/expired JWT with `401`. Frontend auto-refreshed on valid `refreshToken` via single-flight `/api/auth/refresh` and cleanly cleared `sessionStorage` when both tokens failed. | **PASS** |
| **Brute-Force Login Rate Limiting** | 5 consecutive failed logins against `ratelimit.probe@example.com` followed by a 6th login attempt. | Attempts 1–5 returned `401 Unauthorized`; attempt 6 returned `429 Too Many Requests` via `LoginRateLimiter`. | **PASS** |
| **Cross-Customer Data Isolation (IDOR)** | `attacker.sec@example.com` attempted to read/delete `victim.sec@example.com`'s address (`DELETE /api/customers/me/addresses/{id}`), order (`GET /api/orders/{id}`), shipment tracking (`GET /api/orders/{id}/tracking`), and complaint (`GET /api/complaints/{id}`). | All cross-customer requests were rejected (`403` / `404`), returning zero victim data. | **PASS** |
| **SQL Injection (SQLi)** | Submitted `' OR '1'='1'; DROP TABLE products; --` to `GET /api/products/search?query=...` followed by catalog integrity query. | Parameterized Spring Data JPA `LIKE` query returned `200 OK` with `0` matched products; `products` table remained intact. | **PASS** |
| **Cross-Site Scripting (XSS)** | Submitted `<img src=x onerror="window.__xssExecuted=true">` inside customer complaint title/description, then rendered in `admin/complaints.html` and `support.html`. | `UIState.escapeHTML()` HTML-encoded payload literally in DOM; `window.__xssExecuted` evaluated to `false` (`undefined`). | **PASS** |
| **Client-Side Price & Discount Manipulation** | Sent spoofed `price: 1.0`, `effectivePrice: 1.0`, `totalAmount: 1.0`, `discountAmount: 4999.0` on `/api/cart/items` and `/api/orders/checkout`. | Backend ignored client-supplied pricing, persisted authoritative DB price (`5000.00`), and computed order subtotal `5000.00`. | **PASS** |
| **Unauthorized Order Modification** | Customer JWT attempted `PATCH /api/admin/orders/{id}/status` with `{ status: "CANCELLED" }`. | Backend enforced `@PreAuthorize("hasRole('ADMIN')")` / `hasRole("ADMIN")` and returned `403 Forbidden`. | **PASS** |
| **Duplicate Checkout Idempotency** | Two simultaneous `POST /api/orders/checkout` calls with identical `X-Idempotency-Key` header. | Idempotency constraint ensured stock decremented exactly once (`2 -> 1` on `SB-RACE-02`) without duplicate order creation. | **PASS** |
| **Inventory Overselling (Concurrency Race)** | Two distinct authenticated customers (`victim` and `attacker`) each added the last remaining `1` unit of `SB-RACE-02` and fired concurrent checkouts (`Promise.all`). | Pessimistic write lock (`@Lock(PESSIMISTIC_WRITE) findByIdWithLock`) ensured strictly `1` order succeeded and `1` failed; `availableStock` finished at `0` (never negative). | **PASS** |
| **CORS Origin Restriction** | `OPTIONS /api/products` tested with trusted origin vs untrusted origin `https://untrusted-evil-site.example`. | Trusted origin received exact `Access-Control-Allow-Origin`; untrusted origin received no `Access-Control-Allow-Origin` header. | **PASS** |
| **Sensitive Information Exposure** | Inspected `/api/customers/me`, `/api/auth/login`, and scanned all files under `Smartbuy_frontend/js/`. | No BCrypt password hashes, `JWT_SECRET`, `DB_PASSWORD`, JDBC strings, or `DEV_ACTIVATION_KEY` values appeared in responses or frontend JS sources. | **PASS** |

---

## 2. Security Architecture Notes & Hardening Recommendations

1. **Client Token Storage Trade-off (`sessionStorage`):** JWT access and refresh tokens are currently stored in tab-scoped `sessionStorage` (`smartbuy_auth_session`) rather than `localStorage` to limit cross-tab persistence, paired with strict `UIState.escapeHTML()` / `UIState.safeUrl()` XSS defenses across all DOM templates. Long-term hardening could migrate refresh tokens to `HttpOnly; Secure; SameSite=Strict` cookies behind same-origin deployment.
2. **Production Profile Enforcement:** Ensure `SPRING_PROFILES_ACTIVE=prod` is explicitly set in production deployments so `SecurityConfig` automatically denies `/api/auth/dev/**`, `/swagger-ui/**`, and `/v3/api-docs/**` (already verified by `SecurityProdProfileIntegrationTest`).
3. **CSV Export Formula Escaping:** `AdminDashboard.exportCurrentReportCsv()` neutralizes spreadsheet formula prefixes (`=`, `+`, `-`, `@`) before generating CSV downloads.
