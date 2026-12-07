# SmartBuy AI — Full-Stack Automated Test Report

- **Execution Timestamp:** `2026-12-06T15:41:03Z` – `2026-12-06T15:44:25Z` (`2026-12-06 21:14 +05:30`)
- **Frontend Workspace:** `c:\Users\kk139\Smartbuy_frontend` (HTML5, CSS3, Vanilla JS)
- **Backend Workspace:** `c:\Users\kk139\smartbuy_backend` (Java 21, Spring Boot 3.5.8, Spring Security 6, Maven)
- **Browser Engine:** Playwright Test `v1.59.1` (`@playwright/test`) with Chromium (`159.0.8154.6`)
- **HTML Report Artifact:** [playwright-report/index.html](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/playwright-report/index.html)
- **JSON Results Artifact:** [playwright-results.json](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/test-results/playwright-results.json)
- **Reusable QA Runner Script:** [scripts/run-fullstack-qa.ps1](file:///c:/Users/kk139/smartbuy_backend/scripts/run-fullstack-qa.ps1)

---

## 1. Environment & Database Isolation Status

| Check | Status | Details & Evidence |
| :--- | :---: | :--- |
| Backend Maven Compile & Automated Tests | **PASSED** | `mvn test`: **64 / 64** tests passing across 19 Surefire suites (`0` failures, `0` errors, `0` skipped). |
| Frontend Static Server & Backend API Health | **PASSED** | Isolated backend booted cleanly (`GET /api/v1/health` -> `{"application":"SmartBuy AI","status":"RUNNING"}`); static frontend served on `127.0.0.1:5511`. |
| CORS Configuration Verification | **PASSED** | `OPTIONS /api/products` returned `200 OK` with `Access-Control-Allow-Origin` matching configured frontend origin and omitted header for untrusted origins. |
| Live MySQL `localhost:3306` Connectivity & `smartbuy_test_db` | **BLOCKED (Missing Credential)** | Windows service `MYSQL80` is running (`mysql.exe` present), but `DB_PASSWORD` is unset (`ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: NO)`). |
| Test Database Isolation Guarantee | **PASSED (Ephemeral H2 Mode)** | Executed all full-stack Playwright, security, AI, and load suites against Spring Boot `dev,test` profiles (`jdbc:h2:mem:smartbuy_test;MODE=MySQL`). Business MySQL database `smartbuy_db` was never touched or modified. Reusable MySQL runner `.\scripts\run-fullstack-qa.ps1 -UseMysql -DbPassword "<pw>"` is ready once credentials are supplied. |

---

## 2. Summary Metrics

| Suite | Executed | Passed | Failed | Skipped | Pass Rate | Duration |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Backend JUnit / MockMvc / Spring Integration (`mvn test`) | 64 | 64 | 0 | 0 | **100%** | ~32 s |
| Playwright Full-Stack Chromium E2E (`npx playwright test`) | 7 specs | 7 | 0 | 0 | **100%** | 144.46 s |
| HTTP & Concurrent Load Benchmark (`perf-benchmark.js`) | 7 scenarios (520 reqs) | 7 | 0 | 0 | **100%** | ~10.2 s |

*(Note: During intermediate test runs, Playwright captured failure screenshots and execution traces under `e2e-tests/test-results/`, which were used to diagnose and fix real concurrency, link, and responsive CSS defects before achieving a clean 7/7 pass. `playwright.config.js` retains `screenshot: "only-on-failure"`, `trace: "retain-on-failure"`, and `video: "retain-on-failure"`.)*

---

## 3. Executed Playwright Suite Breakdown

| Spec File | Scope Covered | Result | Duration |
| :--- | :--- | :---: | :---: |
| `01-empty-db-cors-auth.spec.js` (Test 1) | CORS preflight allow/reject behavior (`Origin` header enforcement) | **PASSED** | 65 ms |
| `01-empty-db-cors-auth.spec.js` (Test 2) | Empty database UI rendering (`index.html`, `products.html`, `recommendations.html`) with zero mock data | **PASSED** | 1.7 s |
| `01-empty-db-cors-auth.spec.js` (Test 3) | Registration form validation, dev activation (`phoneVerified: false`), login, logout, single-flight session check, refresh token rotation, and expired session cleanup | **PASSED** | 9.0 s |
| `02-customer-admin-workflow.spec.js` | Complete Business Workflow + Customer/Admin Portals: category create/edit, brand create, 4 product lifecycle operations (create, edit price, archive, out-of-stock), inventory restock (`10 -> 18`), coupon `SAVE10` UI creation, profile edit, address create/delete, catalog search/sort/filter, wishlist add/remove, cart qty `+`/`-` & coupon discount, Order #1 COD cancel (`stock 17 -> 18` DB consistency check), Order #2 COD checkout -> Razorpay disabled verification -> admin shipment creation (`SmartBuy Express`) -> `IN_TRANSIT` customer tracking -> `DELIVERED` -> complaint submission + admin reply -> return request + admin `RETURNED` approval -> chatbot query -> dashboard & sales reports DB consistency | **PASSED** | 44.7 s |
| `03-ai-recommendations.spec.js` | Cold-start customer category preferences, browsing history (`VIEW`), purchase history (`PURCHASE`), collaborative co-interaction boost, content similarity (`/similar/{id}`), FBT (`/frequently-bought-together/{id}`), out-of-stock product exclusion, UI rendering in `recommendations.html`, and real click/impression telemetry in `/api/admin/analytics/recommendations` | **PASSED** | 9.7 s |
| `04-security.spec.js` | Admin RBAC (`401`/`403`), tampered JWT (`401`), login brute-force lockout (`429`), cross-customer address/order/tracking/complaint isolation, SQL injection `/api/products/search`, stored/reflected XSS DOM encoding (`__xssExecuted === false`), client price manipulation rejection, duplicate `X-Idempotency-Key` checkout deduplication, concurrent overselling prevention (`availableStock == 0`), and secret leak scan across API/JS | **PASSED** | 8.0 s |
| `05-ui-responsive-audit.spec.js` | Cross-device layout (`1280x800` desktop, `768x1024` tablet, `375x812` mobile) across all **14** customer pages and **13** admin pages (81 viewport checks), desktop internal `<a href>` link integrity check, `0` uncaught `pageerror`s, `0` `console.error`s, `0` unexpected HTTP >= 400 responses | **PASSED** | 46.1 s |

---

## 4. API Integration Coverage

All core customer, admin, AI recommendation, cart, order, shipment, complaint, and chatbot REST domains in `API_MAPPING.md` were exercised end-to-end through real browser interactions and direct HTTP verification:
- **Health & Auth:** `/api/v1/health`, `/api/auth/register`, `/api/auth/dev/activate`, `/api/auth/login`, `/api/auth/refresh`, `/api/auth/logout`.
- **Customer:** `/api/customers/me` (GET/PUT), `/api/customers/me/addresses` (GET/POST/DELETE), `/api/customers/me/preferences` (GET/PUT), `/api/wishlist/**`.
- **Catalog:** `/api/products`, `/api/products/search`, `/api/products/{id}`, `/api/categories`, `/api/brands`.
- **Cart, Coupons & Orders:** `/api/cart`, `/api/cart/items/**`, `/api/cart/coupon`, `/api/orders/checkout`, `/api/payments/initiate`, `/api/orders/{id}/cancel`, `/api/orders/{id}/returns`, `/api/orders/{id}/tracking`.
- **AI & Support:** `/api/interactions`, `/api/recommendations/personalized`, `/similar/{id}`, `/trending`, `/frequently-bought-together/{id}`, `/feedback`, `/api/complaints/**`, `/api/chatbot/message`.
- **Admin:** `/api/admin/dashboard`, `/api/admin/analytics/sales`, `/recommendations`, `/api/admin/categories/**`, `/api/admin/brands`, `/api/admin/products/**`, `/api/admin/inventory/{id}`, `/api/admin/coupons/**`, `/api/admin/orders/**`, `/api/admin/shipments/**`, `/api/admin/customers`, `/api/admin/complaints/**`, `/api/admin/audit-logs`.

---

## 5. Defects Identified & Fixed

1. **Duplicate Session Refresh Race (`js/services/auth-service.js`):** Concurrent `DOMContentLoaded` listeners (`main.js` + `profile.js` / `checkout.js`) invoked `AuthService.checkSession()` twice before `_sessionChecked` turned true, causing duplicate `/api/customers/me` calls and potential refresh-token rotation collisions. Fixed with single-flight `_checkSessionPromise`.
2. **Broken Navigation Links (`Smartbuy_frontend/chat.html`):** Fixed 2 references to nonexistent `help-support.html` (`-> support.html`) and `notifications.html` (`-> support.html#complaints`).
3. **Mobile Responsive Horizontal Overflow (`profile.html`, `checkout.html`, `support.html`, `chat.html`, `css/responsive.css`):**
   - `profile.html` overflowed by `61px` at `375x812` due to un-wrapped flex account header card rows and fixed inline 2/3-column address grids; resolved via `.responsive-form-grid-2`, `.responsive-form-grid-3`, `.responsive-form-grid-asym` classes and header flex wrapping.
   - `chat.html` overflowed by `148px` at `375x812` due to inline `display: flex` on `.nav-links` overriding responsive media rules and missing `min-width: 0` on grid tracks; resolved via `flex-wrap: wrap` + `minmax(0, 1fr)` responsive styling.
4. **Missing Admin Promotional Coupon UI (`admin/payments.html`, `js/pages/admin-dashboard.js`):** Added Promotional Coupons management table, modal (`POST /api/admin/coupons`), and active/inactive toggle (`PATCH /api/admin/coupons/{id}/status`) connected cleanly to backend `AdminCouponController`.
5. **Startup Bootstrap Synchronization (`e2e-tests/global-setup.js`, `perf-benchmark.js`):** Fixed startup race where tests attempted login right as HTTP health opened before `AdminBootstrapRunner` (`CommandLineRunner`) finished committing.
6. **Search Benchmark Target (`e2e-tests/helpers/perf-benchmark.js`):** Updated search benchmark path from `/api/products?search=...` to the actual `ProductController` search route `/api/products/search?query=...`.

---

## 6. Remaining Issues & Pending Integrations

- **Live MySQL `smartbuy_test_db` Execution:** Pending user/CI execution with MySQL `DB_PASSWORD` via `.\scripts\run-fullstack-qa.ps1 -UseMysql`.
- **Online Razorpay Payments:** Disabled cleanly by design (`PaymentException`) until gateway keys/integration are added.
- **Phone OTP Verification:** Postponed (`phoneVerified: false`); `dev`-only activation must stay disabled in `prod`.
- **Unimplemented Backend Admin Screens:** `admin/reviews.html`, `admin/notifications.html`, `admin/settings.html`, and `admin/chatbot/*` show informational notices because corresponding backend endpoints do not exist in OpenAPI.
