# SmartBuy AI — Production Readiness Report

- **Assessment Date:** `2026-12-06`
- **Overall Production Verdict:** **CONDITIONAL NO-GO (Staging / Dev Verified — Production Deployment Blocked by Missing Live MySQL E2E Run & Unconfigured External Gateways)**

---

## 1. Evidence Summary

| Dimension | Evidence Observed | Readiness State |
| :--- | :--- | :---: |
| **Backend Automated Suite** | `mvn test`: **64 / 64** passing (`19` suites, including `SecurityProdProfileIntegrationTest`, `SecurityDevProfileIntegrationTest`, `SecurityAndConcurrencyIntegrationTest`, `RecommendationEngineIntegrationTest`, `FullEndToEndWorkflowIntegrationTest`). | **READY** |
| **Frontend-Backend Integration** | All Customer pages (`14` pages) and Core Admin pages (`13` pages) wired cleanly via centralized OpenAPI-aligned client (`ApiService`, `AuthService`, domain services) with zero mock business data. | **READY** |
| **Playwright Chromium E2E, AI & Responsive Audit** | `npx playwright test`: **7 / 7** passing (`100%`, `144.46 s`), covering empty-DB states, CORS, full COD + complaint + return workflow, hybrid AI recommendations + OOS exclusion, 10 security vectors, and `81` cross-device layout checks (`Desktop 1280x800`, `Tablet 768x1024`, `Mobile 375x812`) with `0` console errors, `0` pageerrors, and `0` broken links. | **READY** |
| **Security Controls** | Verified RBAC `401`/`403`, JWT refresh rotation & expiry cleanup, brute-force `429` lock, IDOR isolation, SQLi parameterization, XSS encoding, server-side pricing, `X-Idempotency-Key` deduplication, pessimistic stock locking, and secret scan. | **READY (with cookie hardening advisory)** |
| **Performance Baseline** | `520` benchmark HTTP requests across 7 scenarios completed with `0` errors (`75.72 req/s` catalog, `103.19 req/s` search, `74.02 req/s` recommendations, `109.22 req/s` burst). | **ACCEPTABLE FOR PILOT / NEEDS MYSQL VERIFICATION** |

---

## 2. Deployment Blockers (Must Resolve Before Production Sign-Off)

1. **BLOCKER 1 — Live MySQL `smartbuy_test_db` Connectivity & Flyway Verification Not Executed:**
   - Windows service `MYSQL80` is running, but `DB_PASSWORD` was not configured in environment variables (`ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: NO)`).
   - Therefore, Playwright browser tests and load benchmarks executed against Spring Boot's isolated in-memory H2 (`MODE=MySQL`) profile rather than a live MySQL `8.0.46` schema (`V1__init_schema.sql` Flyway migrations + MySQL row-level locking).
   - **Action Required:** Execute `.\scripts\run-fullstack-qa.ps1 -UseMysql -DbPassword "<your_password>"` before release to confirm 100% parity on real MySQL `smartbuy_test_db`.
2. **BLOCKER 2 — Online Payment Gateway (Razorpay) Unconfigured:**
   - `PaymentController` / `OrderServiceImpl` intentionally throws `PaymentException` for `ONLINE_RAZORPAY`, and `checkout.html` disables the online payment radio option. Only Cash on Delivery (`COD`) is active.
   - **Action Required:** If online prepaid checkout is required for launch, implement live Razorpay order creation + HMAC webhook signature verification and provide `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET`.
3. **BLOCKER 3 — Customer Phone OTP / Account Activation Strategy in `prod`:**
   - OTP verification is postponed (`phoneVerified: false`), customer registrations default to `active=false`, and `/api/auth/dev/activate` is strictly blocked under `SPRING_PROFILES_ACTIVE=prod` (`SecurityConfig`).
   - **Action Required:** Integrate an SMS OTP verification provider (or email verification flow) before switching public production traffic onto `prod` profile; otherwise newly registered customers cannot self-activate when `prod` profile is active.

---

## 3. Non-Blocking Known Limitations & Technical Debt

- **Secondary Admin UI Views Pending Backend APIs:** `admin/reviews.html`, `admin/notifications.html`, `admin/settings.html`, and `admin/chatbot/*` currently display honest status notices because no corresponding backend REST controllers exist in `/v3/api-docs`.
- **Recommendation Engine Query Scaling:** `RecommendationServiceImpl` filters `productRepository.findAll()` in memory and fetches interacted products individually; add database-filtered queries and batch loading (`findAllById`) before scaling past several thousand products.
- **Browser Token Storage:** Refresh tokens currently reside in tab-scoped `sessionStorage`; migrating to `HttpOnly; Secure; SameSite=Strict` cookies is recommended once frontend and backend share an HTTPS origin.

---

## 4. Reusable Verification Artifacts

- Reusable Full-Stack Runner: [scripts/run-fullstack-qa.ps1](file:///c:/Users/kk139/smartbuy_backend/scripts/run-fullstack-qa.ps1)
- Playwright Test Project: [playwright.config.js](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/playwright.config.js) & [e2e-tests/specs/](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/specs)
- Playwright HTML Report: [e2e-tests/playwright-report/index.html](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/playwright-report/index.html)
- Load Benchmark Script: [e2e-tests/helpers/perf-benchmark.js](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/helpers/perf-benchmark.js)
