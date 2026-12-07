# SmartBuy AI — Frontend Integration Report

## 1. Integration Scope & Architecture
- **Frontend Directory:** `c:\Users\kk139\Smartbuy_frontend` (HTML5, CSS3, Vanilla ES6+ JavaScript)
- **Backend Directory:** `c:\Users\kk139\smartbuy_backend` (Java 21, Spring Boot 3.5.8, Spring Security JWT, MySQL 8.0)
- **API Specification Source:** Live OpenAPI `/v3/api-docs` + backend controller/DTO source audit (`API_MAPPING.md`)
- **Integration Pattern:** Centralized REST HTTP client (`ApiService`) consuming real `/api/**` and `/api/v1/health` endpoints, unwrapping `ApiResponse<T>` (`{ success, message, data, timestamp }`), normalizing Spring Data `Page<T>` responses (`{ content, totalElements, totalPages, number, size, first, last }`), and enforcing zero mock/hardcoded business data.

---

## 2. Centralized Client Architecture

| Module | File | Responsibility |
| :--- | :--- | :--- |
| API Registry | `js/config/api-config.js` | Configurable `BASE_URL` (`window.__SMARTBUY_CONFIG__.API_BASE_URL` -> `localStorage.smartbuy_api_base_url` -> `http://localhost:8080`), request timeout (`15000ms`), and full OpenAPI endpoint map. |
| HTTP Client | `js/services/api-service.js` | `get/post/put/patch/delete`, JWT `Authorization: Bearer` header injection, single-flight refresh token rotation via `POST /api/auth/refresh` on `401`, `ApiErrorResponse` parsing, `unwrap()`, `normalizePage()`, global loading (`smartbuy:loading`) and auth events (`smartbuy:unauthorized`, `smartbuy:forbidden`). |
| Auth & Session | `js/services/auth-service.js` | Tab-scoped `sessionStorage` persistence (`smartbuy_auth_session`), `login`, `register`, `devActivate`, `refreshAccessToken`, `changePassword`, `logout`, `checkSession()` verification via `GET /api/customers/me`, and `isAdmin()` / `isCustomer()` role checks. |
| Catalog Service | `js/services/product-service.js` | Product listing/search/filter/sorting (`createdAt,desc`, `price,asc`, `price,desc`, `averageRating,desc`), category/brand lookup, reviews, and DTO normalization (`effectivePrice`, `primaryImageUrl`, `attributesJson`, `availableStock`). |
| Cart Service | `js/services/cart-service.js` | Persistent backend cart (`/api/cart`, `/api/cart/items`, `/api/cart/coupon`) and `CART` recommendation interaction logging. |
| Order & Payment | `js/services/order-service.js` | Idempotent `COD` checkout (`POST /api/orders/checkout` with `X-Idempotency-Key`), `COD` payment initiation (`POST /api/payments/initiate`), order history/details, cancellation, return request (`POST /api/orders/{id}/returns`), and delivery tracking. |
| Customer & Support | `js/services/customer-service.js` | Profile CRUD, account deactivation, address CRUD, customer preferences, search history, wishlist (`wishlistItemId` removal mapping), and complaints APIs. |
| AI Recommendations | `js/services/recommendation-service.js` | Personalized (`GET /api/recommendations/personalized`), similar (`similar/{id}`), trending (`trending`), frequently bought together (`frequently-bought-together/{id}`), feedback logging, and `POST /api/interactions`. |
| Admin Service | `js/services/admin-service.js` | Authenticated `ROLE_ADMIN` calls for dashboard, sales/customer/delivery/recommendation analytics, audit logs, product/category/brand/inventory management, order/shipment transitions, customer activation toggles, complaints, and coupons. |
| Chatbot & Support APIs | `js/services/chatbot-api.js`, `js/services/support-api.js` | Connected to `/api/chatbot/message`, `/api/chatbot/conversations`, and `/api/complaints/**`. |
| UI & XSS Utilities | `js/ui-state.js` | Shared `escapeHTML()`, `safeUrl()`, INR currency formatter, star ratings renderer, toast notifications, loading skeletons, empty states, error states, and unauthorized prompts. |

---

## 3. Customer Portal Integration Summary

- **Authentication (`login.html`, `register.html`, `js/pages/auth.js`):** Connected customer registration (`^[6-9][0-9]{9}$` phone validation, `active=false`), restricted local dev activation panel (`POST /api/auth/dev/activate`, without simulating phone verification), role-aware safe redirect validation (`_safeRedirectUrl`), and error handling (`401`, `403`, `429`).
- **Home & Navigation (`index.html`, `js/main.js`, `js/pages/home.js`):** Dynamic auth state header, live backend cart counter/drawer, live categories, featured products, personalized/trending AI sections, and authenticated customer notifications.
- **Catalog, Search, Filter & Details (`products.html`, `product-details.html`, `compare.html`, `js/pages/products.js`, `js/pages/compare.js`):** Multi-facet filtering (search keyword + Enter/button trigger, category, brand selector, price range, in-stock toggle, backend sorting, pagination), product specification rendering, customer reviews, similar & co-purchase AI recommendations, and interaction telemetry (`VIEW`, `SEARCH`, `CART`, `WISHLIST`, `REC_CLICK`).
- **Recommendations (`recommendations.html`, `js/pages/recommendations.js`):** Real hybrid recommendation cards (`personalized` + `trending`) and active user preference signals; clean cold-start / empty-database states when insufficient interactions exist.
- **Cart & Checkout (`cart.html`, `checkout.html`, `js/pages/cart.js`, `js/pages/checkout.js`):** Live cart item increment/decrement/remove, server-validated promo coupon apply/remove, saved delivery address picker + inline address creation, Cash on Delivery (`COD`) checkout enabled end-to-end, and Razorpay online option explicitly disabled (`disabled` + notice banner).
- **Orders, Tracking, Profile, Wishlist & Support (`orders.html`, `tracking.html`, `profile.html`, `wishlist.html`, `support.html`, `chat.html`):** Paginated order history with Cancel & Return Request actions; real shipment tracking timeline (`tracking.js`); profile editing (`fullName`, `phoneNumber`), password change, full address CRUD, AI preference editing & search history; DB-synced wishlist; complaint submission + admin reply thread rendering; and live backend support chatbot (`chat.html`).

---

## 4. Admin Portal Integration & RBAC Summary

- **RBAC Guard (`js/pages/admin-dashboard.js`):** Every admin page awaits `AuthService.checkSession()` and enforces `AuthService.isAuthenticated() && AuthService.isAdmin()` before issuing any `/api/admin/**` call. Unauthenticated or non-admin `CUSTOMER` sessions render a `403 Forbidden` / Sign-In prompt without leaking admin UI views or telemetry, reinforced by backend `SecurityConfig` (`hasRole("ADMIN")`).
- **Connected Admin Modules:**
  - `admin/dashboard.html`: Live KPI cards from `GET /api/admin/dashboard`, sales analytics visualization (`GET /api/admin/analytics/sales`), and recent orders inspector.
  - `admin/products.html`: Dynamic category & brand dropdowns, SKU/price/discount/initialStock/tags/specs/image creation (`POST /api/admin/products`), editing + stock delta sync (`PUT /api/admin/products/{id}` + `PATCH /api/admin/inventory/{id}`), archive/restore, and multi-filter table. Newly created products immediately appear in the customer portal (`products.html`, `index.html`).
  - `admin/categories.html`: Category creation/editing and Brand listing/creation (`POST /api/admin/brands`).
  - `admin/inventory.html`: Warehouse stock balance views (`All`, `Low Stock <= 5`, `Out of Stock`), plus real delta stock adjustment drawer with mandatory audit reason.
  - `admin/orders.html`, `admin/deliveries.html`, `admin/returns.html`, `admin/payments.html`: Order inspection drawer, `OrderStatus` lifecycle transitions, shipment creation (`SmartBuy Express` / `SBX-...`), delivery hub tracking updates (`LABEL_CREATED` .. `DELIVERED`), `RETURN_REQUESTED` -> `RETURNED` approvals, and payment channel/status reconciliation.
  - `admin/customers.html`: Registered shopper directory and `active` status toggle (`PATCH /api/admin/customers/{id}/status`).
  - `admin/complaints.html`: Ticket filtering, status transitions (`OPEN`, `IN_PROGRESS`, `WAITING_FOR_CUSTOMER`, `RESOLVED`, `CLOSED`), conversation thread viewer, and official admin reply submission.
  - `admin/ai-analytics.html` & `admin/reports.html`: Recommendation CTR/conversion metrics (`GET /api/admin/analytics/recommendations`), multi-dataset aggregate reports, audit log table, and CSV-injection-safe export.
  - `admin/profile.html`: Administrator profile update (`PUT /api/customers/me`).
- **Honest UI Notices (Unimplemented Backend Endpoints):** `admin/reviews.html`, `admin/notifications.html`, `admin/settings.html`, and `admin/chatbot/*` were checked against the live OpenAPI spec; because the backend does not currently expose admin endpoints for review moderation, broadcast notifications, or runtime store property writes, those views display transparent status notices rather than simulating local updates.

---

## 5. Security & Production Data Safeguards

- **Token & Session Handling:** Tokens are held in tab-scoped `sessionStorage` (`smartbuy_auth_session`), sent only via `Authorization: Bearer <token>`, rotated via `/api/auth/refresh`, and cleared on explicit logout or unrecoverable `401`. No JWT secrets, database credentials, or `DEV_ACTIVATION_KEY` values exist in frontend code.
- **XSS & Redirect Hardening:** All dynamic strings pass through `UIState.escapeHTML()` before HTML insertion, URLs pass through `UIState.safeUrl()` (`http:`/`https:`/safe relative paths only), login redirects are sanitized against open-redirect payloads via `_safeRedirectUrl()`, and CSV exports escape formula prefixes (`=`, `+`, `-`, `@`).
- **No Mock Data:** Removed hardcoded product arrays, fake reviews, simulated recommendation outputs, fake payment success responses, and fake order/tracking records across all integrated scripts. Empty database states display structured empty-state UI cards.

---

## 6. Issues Found & Fixed During Browser Integration

1. **Modal & Drawer CSS Class Mismatch (`admin-dashboard.js` vs `css/dashboard.css`):** Modals (`#product-form-modal`, `#category-form-modal`, `#brand-form-modal`) and drawers (`#admin-general-drawer`) remained invisible when using `.open` because `dashboard.css` activates them on `.active`; updated `admin-dashboard.js` and aligned `.status-pill` / `.stock-badge` / `.admin-stat-card` classes.
2. **Duplicate Script Import (`admin/products.html`):** Removed duplicate `<script src="../js/services/product-service.js"></script>` causing `SyntaxError: Identifier 'ProductService' has already been declared`.
3. **Mobile Admin Horizontal Overflow (`css/dashboard.css`):** Fixed `354px` mobile horizontal overflow at `375x812` by adding `min-width: 0; overflow-x: hidden;` to `.admin-main-viewport` and `overflow-x: auto;` to `.admin-card-container`, plus responsive topbar/padding breakpoints.
4. **Spurious 404 Tracking Probe (`tracking.js`, `admin-dashboard.js`):** Prevented querying `GET /api/orders/{id}/tracking` while orders remain in `PENDING_PAYMENT`, `CONFIRMED`, or `CANCELLED` (before a shipment exists), eliminating noisy 404 console errors right after COD checkout.
5. **Stale Order Drawer State (`admin-dashboard.js`):** Updated `openOrderDrawer` after `createShipment()` to reload the fresh `OrderResponse` and pass the created `ShipmentResponse` so the UI immediately transitions to tracking telemetry.
