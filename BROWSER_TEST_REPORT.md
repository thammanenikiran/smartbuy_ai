# SmartBuy AI — Browser Automated Integration Test Report

- **Test Execution Timestamp:** `2026-12-03T17:22:47.546Z` (`2026-12-03 22:52:47 +05:30`)
- **Browser Automation Framework:** Playwright (`playwright-core`) driving headless Google Chrome (`C:\Program Files\Google\Chrome\Application\chrome.exe`)
- **Result Summary:** **14 / 14 Passed (`0` Failed)** — Exit Code `0`

---

## 1. Isolated Test Environment (Zero Contamination Policy)

To guarantee the business MySQL database (`smartbuy_db`) and running `http://localhost:8080` service remained completely untouched:
- **Isolated Backend Instance:** Booted `target\smartbuy-backend-0.0.1-SNAPSHOT.jar` via `PropertiesLauncher` with H2 driver on a dedicated dynamically allocated port (`8089`) and `spring.profiles.active=dev,test` (`src/test/resources/application-test.properties`).
- **Isolated Test Database:** In-memory H2 in MySQL compatibility mode (`jdbc:h2:mem:smartbuy_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1`, `ddl-auto=create-drop`).
- **Isolated Frontend Origin:** Served `c:\Users\kk139\Smartbuy_frontend` over Node HTTP server at `http://127.0.0.1:5511` with CORS origin permitted on the test backend and `localStorage.smartbuy_api_base_url` routed cleanly to `http://localhost:8089`.
- **Temporary Test Fixtures Only:** Admin bootstrap account (`bootstrap-admin@smartbuy.ai`), test shopper (`aarav.e2e@example.com`), category `Audio & ANC`, brand `Sony`, 2 test products, COD order `#1`, shipment, and complaint existed exclusively inside the ephemeral in-memory H2 instance and were destroyed upon process termination.

---

## 2. Executed End-to-End Test Cases

| Test ID | Test Case | Result | Duration | Observed Verification |
| :--- | :--- | :--- | :---: | :--- |
| **T01** | Unauthorized access prevention (unauthenticated admin & checkout) | **PASSED** | 1486 ms | Unauthenticated navigation to `admin/dashboard.html` rendered `Administrator Sign-In Required`; `checkout.html` rendered `Sign In Required for Checkout`. |
| **T02** | Admin login & live dashboard KPIs | **PASSED** | 1529 ms | Logged in via `login.html` as `bootstrap-admin@smartbuy.ai`; redirected to `admin/dashboard.html`; topbar rendered `Bootstrap Test Admin`; KPI cards rendered live counts. |
| **T03** | Admin category, brand & product creation | **PASSED** | 1502 ms | Created category `Audio & ANC`, brand `Sony`, and 2 products (`SB-ANC-900` / `SmartBuy Studio ANC 900`, `SB-DAC-200` / `SmartBuy Hi-Res USB DAC`) in real DB. |
| **T04** | Customer registration, dev activation & login | **PASSED** | 2590 ms | Registered `Aarav Verma` (`aarav.e2e@example.com`), activated via UI dev activation panel (`integration-test-dev-key`, preserving `phoneVerified: false`), and logged in to `index.html`. |
| **T05** | Unauthorized role prevention (customer blocked from admin UI & API) | **PASSED** | 618 ms | Customer session visiting `admin/dashboard.html` rendered `403 Forbidden — Administrator Access Required`; direct fetch to `/api/admin/dashboard` with customer JWT returned HTTP `403`. |
| **T06** | Product visibility, search & filtering in customer catalog | **PASSED** | 645 ms | Admin-created products appeared in `products.html`; searching `ANC 900` + Enter filtered cleanly to 1 matching card; reset restored full list (`Product ID 1`). |
| **T07** | Product details, interaction telemetry & AI recommendation display | **PASSED** | 1155 ms | Opened `product-details.html?id=1`, recorded `VIEW` interaction, loaded Similar Products & FBT cards, and verified real `personalized` / `trending` grids in `recommendations.html`. |
| **T08** | Shopping cart add, quantity update & total calculation | **PASSED** | 2020 ms | Added product `#1` via `#btn-details-add`, opened `cart.html`, incremented quantity (`1 -> 2`) via `.btn-cart-inc`, and verified cart persistence. |
| **T09** | COD checkout & Razorpay disabled check | **PASSED** | 1450 ms | Verified `ONLINE_RAZORPAY` radio input is `disabled`, saved Indian delivery address, placed `COD` order, and redirected to `tracking.html?orderId=1&success=true` (`CONFIRMED`). |
| **T10** | Admin order status update, shipment creation & customer tracking | **PASSED** | 4058 ms | Admin opened order `#1`, created shipment (`SmartBuy Express`), advanced order status to `PACKED`, updated shipment to `IN_TRANSIT` at `Bengaluru Logistics Hub`, and customer verified `tracking.html?orderId=1`. |
| **T11** | Customer complaint submission & admin official reply | **PASSED** | 2713 ms | Customer submitted `DELIVERY_DELAY` complaint (`Outer box corner scuffed`) in `support.html`; admin set status `IN_PROGRESS` and posted reply; customer reload showed admin reply in thread. |
| **T12** | Customer support chatbot backend response | **PASSED** | 596 ms | Sent `"Where is my order?"` in `chat.html` and verified live backend response rendered in `.chat-main-body`. |
| **T13** | Responsive layout overflow check (Desktop `1280x800` & Mobile `375x812`) | **PASSED** | 4507 ms | Verified `scrollWidth <= innerWidth` (no horizontal overflow) across `index.html`, `products.html`, `checkout.html`, and `admin/dashboard.html` at both `1280x800` and `375x812`. |
| **T14** | Browser console errors & unexpected failed API requests audit | **PASSED** | 0 ms | **`0` uncaught `pageerrors`**, **`0` `console.error` events**, and **`0` unexpected HTTP >= 400 responses** across the entire Playwright run. |

---

## 3. Defects Caught & Fixed Across Test Iterations

| Iteration | Failure Observed | Root Cause | Resolution & Re-Test Status |
| :--- | :--- | :--- | :--- |
| Run 1 | `T03` timed out waiting for `#cat-name` visibility | `admin-dashboard.js` added `.open` to modals/drawers while `css/dashboard.css` activates on `.active` | Updated all modal/drawer toggles in `admin-dashboard.js` to `.active` (verified fixed in Run 2). |
| Run 2 | `T14` caught `Identifier 'ProductService' has already been declared` on `admin/products.html` | Duplicate `<script src="../js/services/product-service.js"></script>` tag | Removed duplicate tag (verified `0` pageerrors in Run 3 & Run 4). |
| Run 2 | `T13` caught `354px` mobile horizontal overflow on `admin/dashboard.html` (`375x812`) | `.admin-main-viewport` lacked `min-width: 0; overflow-x: hidden;` and `.admin-card-container` used `overflow: hidden` | Updated `css/dashboard.css` responsive layout rules and table overflow container (`T13` **PASSED** in Run 3 & Run 4). |
| Run 2 | `T06` timed out waiting for search results after `fill()` | Catalog search executes on `Enter` key or `#btn-catalog-search` click | Updated `T06` to submit search with `Enter` (`T06` **PASSED** in Run 3 & Run 4). |
| Run 3 | `T14` reported HTTP `404` logs on `/api/orders/1/tracking` before shipment creation | `tracking.js` and `admin-dashboard.js` queried `/tracking` while order status was still `CONFIRMED` | Gated `/tracking` calls in `tracking.js` and `admin-dashboard.js` when status is `PENDING_PAYMENT`, `CONFIRMED`, or `CANCELLED` (`T14` **PASSED** in Run 4). |
| Run 4 | `T10` drawer stayed on "Create Shipment" after creating shipment from `CONFIRMED` order | `openOrderDrawer()` reused stale cached `order` object with old `CONFIRMED` status | Reloaded fresh order & passed created shipment into `openOrderDrawer()` (`T01`–`T14` **14/14 PASSED** in final run). |

---

## 4. Pending External Integrations & Known Scope Boundaries

- **Online Payment Gateway (Razorpay):** Intentionally disabled until live `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` credentials and external gateway API verification are configured. Cash on Delivery (`COD`) is active and verified end-to-end.
- **Phone OTP Verification:** Postponed (`phoneVerified: false`). Local testing uses restricted `dev`-profile activation (`POST /api/auth/dev/activate`), which is disabled in `prod`.
- **Unimplemented Backend Admin Modules:** Review moderation (`admin/reviews.html`), broadcast notification dispatch (`admin/notifications.html`), runtime settings persistence (`admin/settings.html`), and chatbot knowledge-base/inbox CRUD (`admin/chatbot/*`) have no corresponding backend REST endpoints in `/v3/api-docs` and remain informational placeholders.
