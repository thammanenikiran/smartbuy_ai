# SmartBuy AI — Frontend-to-Backend API Mapping

Generated from live OpenAPI specification (`GET /v3/api-docs`) and backend controller/DTO source inspection in `c:\Users\kk139\smartbuy_backend`.

- **Backend Base URL:** `http://localhost:8080`
- **Authentication:** Stateless JWT Bearer (`Authorization: Bearer <token>`) with SHA-256 hashed refresh token rotation (`POST /api/auth/refresh`).
- **Response Envelope:** Most endpoints return `ApiResponse<T>`:
  ```json
  { "success": true, "message": "...", "data": {}, "timestamp": "..." }
  ```
  Direct (unwrapped) responses: `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/refresh`, `GET /api/v1/health`, `GET /actuator/health`.
- **Error Envelope:** `ApiErrorResponse`:
  ```json
  { "success": false, "errorCode": "...", "message": "...", "errors": ["..."], "traceId": "...", "timestamp": "..." }
  ```
- **Pagination (`Page<T>` inside `ApiResponse.data`):**
  `{ content: [], totalElements, totalPages, number, size, first, last, empty }`

---

## 1. Health & System

| Frontend Consumer | Method | Backend Endpoint | Auth | Request Payload / Query | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Admin topbar status pill, API diagnostics | `GET` | `/api/v1/health` | Public | None | `{ application, status }` |
| Actuator health check | `GET` | `/actuator/health` | Public | None | `{ status: "UP" }` |

---

## 2. Authentication & Session (`/api/auth`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Request Fields | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `register.html` / `AuthService.register` | `POST` | `/api/auth/register` | Public | `{ fullName, email, phoneNumber, password }` (`phoneNumber`: `^[6-9][0-9]{9}$`, `password`: 8–72 chars) | `{ userId, message, phoneVerified: false }` (user created with `active: false`) |
| `register.html`, `login.html` (dev testing only) / `AuthService.devActivate` | `POST` | `/api/auth/dev/activate` | Public (`dev` profile only; denied in `prod`) | `{ email, activationKey }` | `ApiResponse<Void>` (`phoneVerified` stays `false`) |
| `login.html` / `AuthService.login` | `POST` | `/api/auth/login` | Public (rate-limited 5/15m) | `{ email, password }` | `{ userId, fullName, email, role, token, tokenType, expiresIn, refreshToken }` |
| `ApiService` auto-refresh on `401` / `AuthService.refreshToken` | `POST` | `/api/auth/refresh` | Public | `{ refreshToken }` | `{ userId, fullName, email, role, token, tokenType, expiresIn, refreshToken }` |
| `AuthService.logout` | `POST` | `/api/auth/logout` | Public | `{ refreshToken }` (optional) | `ApiResponse<Void>` |
| `profile.html` / `AuthService.changePassword` | `POST` | `/api/auth/change-password` | Authenticated | `{ currentPassword, newPassword }` | `ApiResponse<Void>` |

---

## 3. Customer Profile, Addresses, Preferences & Search History (`/api/customers/me`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Request Fields / Params | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `AuthService.checkSession`, `profile.html` | `GET` | `/api/customers/me` | Authenticated | None | `ApiResponse<UserProfileResponse>` (`id, fullName, email, phoneNumber, role, phoneVerified, active, createdAt`) |
| `profile.html` | `PUT` | `/api/customers/me` | Authenticated | `{ fullName, phoneNumber? }` | `ApiResponse<UserProfileResponse>` |
| `profile.html` | `POST` | `/api/customers/me/deactivate` | Authenticated | None | `ApiResponse<Void>` |
| `profile.html`, `checkout.html` | `GET` | `/api/customers/me/addresses` | Authenticated | None | `ApiResponse<AddressResponse[]>` (`id, recipientName, phoneNumber, addressLine1, addressLine2, city, state, postalCode, country, addressType, isDefault, createdAt`) |
| `profile.html`, `checkout.html` | `POST` | `/api/customers/me/addresses` | Authenticated | `{ recipientName, phoneNumber, addressLine1, addressLine2?, city, state, postalCode, country, addressType, default }` | `ApiResponse<AddressResponse>` |
| `profile.html` | `PUT` | `/api/customers/me/addresses/{id}` | Authenticated | Same as create address | `ApiResponse<AddressResponse>` |
| `profile.html` | `DELETE` | `/api/customers/me/addresses/{id}` | Authenticated | Path `id` | `ApiResponse<Void>` |
| `profile.html` | `GET` | `/api/customers/me/preferences` | Authenticated | None | `ApiResponse<CustomerPreferenceResponse>` (`id, preferredCategories, preferredBrands, emailNotifications, smsNotifications, promotionalNotifications, updatedAt`) |
| `profile.html` | `PUT` | `/api/customers/me/preferences` | Authenticated | `{ preferredCategories, preferredBrands, emailNotifications, smsNotifications, promotionalNotifications }` | `ApiResponse<CustomerPreferenceResponse>` |
| `products.html` / `index.html` search | `GET` | `/api/customers/me/history/search` | Authenticated | Query `limit` (default `10`) | `ApiResponse<String[]>` |
| `products.html` / `index.html` search | `POST` | `/api/customers/me/history/search` | Authenticated | `{ query }` | `ApiResponse<Void>` |

---

## 4. Product Catalogue, Categories, Brands & Reviews (`/api/products`, `/api/categories`, `/api/brands`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Query / Body | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `products.html`, `index.html`, `admin/products.html`, `admin/inventory.html` | `GET` | `/api/products` | Public | `categoryId`, `brandId`, `minPrice`, `maxPrice`, `minRating`, `inStockOnly`, `page`, `size`, `sort` (`createdAt,desc`, `price,asc`, `price,desc`, `averageRating,desc`) | `ApiResponse<Page<ProductResponse>>` |
| `products.html`, header search, `compare.html` | `GET` | `/api/products/search` | Public | `query` (required), `page`, `size`, `sort` | `ApiResponse<Page<ProductResponse>>` |
| `product-details.html`, `compare.html`, quick view | `GET` | `/api/products/{id}` | Public (logs `BrowsingHistory` if JWT sent) | Path `id` | `ApiResponse<ProductDetailResponse>` |
| `product-details.html` | `GET` | `/api/products/{id}/related` | Public | Path `id`, query `limit` (default `6`) | `ApiResponse<ProductResponse[]>` |
| `product-details.html` | `GET` | `/api/products/{id}/reviews` | Public | Path `id`, `page`, `size` | `ApiResponse<Page<ReviewResponse>>` |
| `product-details.html` | `POST` | `/api/products/{id}/reviews` | Authenticated | `{ rating (1-5), comment }` | `ApiResponse<ReviewResponse>` (`verifiedPurchase` computed from delivered orders) |
| `index.html`, `products.html`, `admin/categories.html`, `admin/products.html` | `GET` | `/api/categories` | Public | None | `ApiResponse<CategoryResponse[]>` |
| Category lookup | `GET` | `/api/categories/{id}` | Public | Path `id` | `ApiResponse<CategoryResponse>` |
| `products.html`, `admin/categories.html`, `admin/products.html` | `GET` | `/api/brands` | Public | None | `ApiResponse<BrandResponse[]>` |
| Brand lookup | `GET` | `/api/brands/{id}` | Public | Path `id` | `ApiResponse<BrandResponse>` |

---

## 5. Wishlist (`/api/wishlist`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Body / Path | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `wishlist.html`, navbar badge | `GET` | `/api/wishlist` | Authenticated | None | `ApiResponse<WishlistItemResponse[]>` (`id`, `productId`, `sku`, `productName`, `price`, `effectivePrice`, `availableStock`, `inStock`, `primaryImageUrl`, `addedAt`) |
| `products.html`, `product-details.html`, `wishlist.html` | `POST` | `/api/wishlist/items` | Authenticated | `{ productId }` | `ApiResponse<WishlistItemResponse>` |
| `wishlist.html`, heart toggle | `DELETE` | `/api/wishlist/items/{id}` | Authenticated | Path `id` = `WishlistItem.id` | `ApiResponse<Void>` |

---

## 6. Shopping Cart & Coupons (`/api/cart`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Body / Path | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Cart drawer, `cart.html`, `checkout.html` | `GET` | `/api/cart` | Authenticated | None | `ApiResponse<CartResponse>` (`cartId, items, totalItems, subtotal, couponCode, couponDiscount, deliveryCharge, taxAmount, finalPayableAmount`) |
| Add to Cart buttons | `POST` | `/api/cart/items` | Authenticated | `{ productId, quantity }` | `ApiResponse<CartResponse>` |
| Cart drawer & `cart.html` | `PUT` | `/api/cart/items/{id}` | Authenticated | `{ quantity }` (`id` = `CartItem.id`) | `ApiResponse<CartResponse>` |
| Cart drawer & `cart.html` | `DELETE` | `/api/cart/items/{id}` | Authenticated | Path `id` = `CartItem.id` | `ApiResponse<CartResponse>` |
| `cart.html` | `DELETE` | `/api/cart` | Authenticated | None | `ApiResponse<Void>` |
| `cart.html` | `POST` | `/api/cart/coupon` | Authenticated | `{ couponCode }` | `ApiResponse<CartResponse>` |
| `cart.html` | `DELETE` | `/api/cart/coupon` | Authenticated | None | `ApiResponse<CartResponse>` |

---

## 7. Orders, Payments & Delivery Tracking (`/api/orders`, `/api/payments`, `/api/shipments`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Body / Params | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `checkout.html` | `POST` | `/api/orders/checkout` | Authenticated | Header `X-Idempotency-Key` (optional); Body `{ deliveryAddressId, paymentMethod: "COD", idempotencyKey?, notes? }` (online Razorpay disabled) | `ApiResponse<OrderResponse>` |
| `orders.html`, `profile.html` | `GET` | `/api/orders` | Authenticated | `page`, `size`, `sort` | `ApiResponse<Page<OrderResponse>>` |
| `tracking.html`, `orders.html` | `GET` | `/api/orders/{id}` | Authenticated (owner or admin) | Path `id` | `ApiResponse<OrderResponse>` |
| `orders.html` | `POST` | `/api/orders/{id}/cancel` | Authenticated (owner) | `{ reason? }` | `ApiResponse<OrderResponse>` |
| `orders.html`, `support.html` | `POST` | `/api/orders/{id}/returns` | Authenticated (owner, `DELIVERED` order) | `{ reason }` (5–500 chars) | `ApiResponse<OrderResponse>` |
| `checkout.html` (COD init) | `POST` | `/api/payments/initiate` | Authenticated | `{ orderId }` | `ApiResponse<PaymentInitiateResponse>` (`onlinePaymentEnabled: false` for Razorpay) |
| Online payment verify (disabled) | `POST` | `/api/payments/verify` | Authenticated | `{ orderId, paymentId, orderTransactionId?, signature? }` | Disabled (`400 INVALID_OPERATION`) |
| `tracking.html`, `orders.html` | `GET` | `/api/orders/{id}/tracking` | Authenticated (owner or admin) | Path `id` = `orderId` | `ApiResponse<ShipmentResponse>` (`id, orderId, orderNumber, trackingNumber, carrierName, status, estimatedDeliveryDate, deliveredAt, events[]`) |
| Shipment lookup | `GET` | `/api/shipments/{id}` | Authenticated (owner or admin) | Path `id` = `shipmentId` | `ApiResponse<ShipmentResponse>` |

---

## 8. AI Hybrid Recommendations & Interactions (`/api/recommendations`, `/api/interactions`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Query / Body | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `index.html`, `recommendations.html` | `GET` | `/api/recommendations/personalized` | Authenticated | Query `limit` (default `10`) | `ApiResponse<RecommendationResponse[]>` (`productId, sku, name, categoryName, brandName, price, effectivePrice, primaryImageUrl, score, explanation`) |
| `product-details.html` | `GET` | `/api/recommendations/similar/{productId}` | Public | Query `limit` (default `6`) | `ApiResponse<RecommendationResponse[]>` |
| `index.html`, `recommendations.html` | `GET` | `/api/recommendations/trending` | Public | Query `limit` (default `10`) | `ApiResponse<RecommendationResponse[]>` |
| `product-details.html`, `cart.html` | `GET` | `/api/recommendations/frequently-bought-together/{productId}` | Public | Query `limit` (default `4`) | `ApiResponse<RecommendationResponse[]>` |
| Recommendation card clicks/impressions | `POST` | `/api/recommendations/feedback` | Authenticated | `{ productId, recommendationType, action }` (`IMPRESSION`, `CLICK`, `DISMISS`, `PURCHASE`) | `ApiResponse<Void>` |
| Product view, cart add, wishlist add, search | `POST` | `/api/interactions` | Authenticated | `{ productId, interactionType, context? }` (`VIEW`, `SEARCH`, `REC_IMPRESSION`, `REC_CLICK`, `WISHLIST`, `REVIEW`, `CART`, `PURCHASE`) | `ApiResponse<Void>` |

---

## 9. Customer Complaints & Support Chatbot (`/api/complaints`, `/api/chatbot`)

| Frontend Page / Service | Method | Backend Endpoint | Auth | Body / Query | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `support.html` | `POST` | `/api/complaints` | Authenticated | `{ orderId?, category, priority?, title, description }` (`title`: 5–200, `description`: 10–2000) | `ApiResponse<ComplaintResponse>` |
| `support.html` | `GET` | `/api/complaints` | Authenticated | `page`, `size`, `sort` | `ApiResponse<Page<ComplaintResponse>>` |
| `support.html` | `GET` | `/api/complaints/{id}` | Authenticated (owner or admin) | Path `id` | `ApiResponse<ComplaintResponse>` |
| `support.html` | `POST` | `/api/complaints/{id}/messages` | Authenticated (owner) | `{ message }` | `ApiResponse<ComplaintResponse>` |
| `chat.html`, chatbot widget | `POST` | `/api/chatbot/message` | Authenticated | `{ conversationId?, message }` | `ApiResponse<ChatMessageResponse>` (`conversationId, sender, message, intent, suggestedActions, timestamp`) |
| `chat.html`, chatbot widget | `GET` | `/api/chatbot/conversations` | Authenticated | `page`, `size`, `sort` | `ApiResponse<Page<ConversationResponse>>` |
| `chat.html`, chatbot widget | `GET` | `/api/chatbot/conversations/{id}` | Authenticated (owner) | Path `id` | `ApiResponse<ConversationResponse>` |

---

## 10. Administrator Endpoints (`/api/admin/**` — `ROLE_ADMIN` Required)

| Admin Page / Operation | Method | Backend Endpoint | Auth | Request Fields / Params | Response Structure |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `admin/dashboard.html` | `GET` | `/api/admin/dashboard` | `ROLE_ADMIN` | None | `ApiResponse<DashboardSummaryResponse>` (`totalRevenue, totalOrders, totalCustomers, totalProducts, lowStockCount, pendingOrders, openComplaints`) |
| `admin/dashboard.html`, `admin/reports.html`, `admin/payments.html` | `GET` | `/api/admin/analytics/sales` | `ROLE_ADMIN` | None | `ApiResponse<SalesAnalyticsResponse>` (`totalRevenue, totalOrders, averageOrderValue, totalRefunds, netRevenue`) |
| `admin/reports.html` | `GET` | `/api/admin/analytics/customers` | `ROLE_ADMIN` | None | `ApiResponse<CustomerAnalyticsResponse>` (`totalCustomers, activeCustomers, inactiveCustomers`) |
| `admin/reports.html`, `admin/deliveries.html` | `GET` | `/api/admin/analytics/delivery` | `ROLE_ADMIN` | None | `ApiResponse<DeliveryAnalyticsResponse>` (`totalShipments, deliveredShipments, inTransitShipments, failedShipments, totalReturnRequests`) |
| `admin/ai-analytics.html`, `admin/reports.html` | `GET` | `/api/admin/analytics/recommendations` | `ROLE_ADMIN` | None | `ApiResponse<RecommendationMetricsResponse>` (`totalImpressions, totalClicks, clickThroughRate, totalPurchases, conversionRate, insufficientData, message`) |
| `admin/reports.html` / Audit Trail | `GET` | `/api/admin/audit-logs` | `ROLE_ADMIN` | `page`, `size` | `ApiResponse<Page<AuditLogResponse>>` |
| `admin/products.html` | `POST` | `/api/admin/products` | `ROLE_ADMIN` | `{ sku, name, description?, categoryId, brandId?, price, discountPercentage?, initialStock?, tags?, attributesJson?, imageUrls? }` | `ApiResponse<ProductDetailResponse>` |
| `admin/products.html` | `PUT` | `/api/admin/products/{id}` | `ROLE_ADMIN` | `{ name, description?, categoryId, brandId?, price, discountPercentage?, active?, tags?, attributesJson?, imageUrls? }` | `ApiResponse<ProductDetailResponse>` |
| `admin/products.html` (archive) | `DELETE` | `/api/admin/products/{id}` | `ROLE_ADMIN` | Path `id` | `ApiResponse<Void>` |
| `admin/products.html` (restore) | `POST` | `/api/admin/products/{id}/restore` | `ROLE_ADMIN` | Path `id` | `ApiResponse<Void>` |
| `admin/categories.html` | `POST` | `/api/admin/categories` | `ROLE_ADMIN` | `{ name, description?, parentCategoryId? }` | `ApiResponse<CategoryResponse>` |
| `admin/categories.html` | `PUT` | `/api/admin/categories/{id}` | `ROLE_ADMIN` | `{ name, description?, parentCategoryId? }` | `ApiResponse<CategoryResponse>` |
| `admin/categories.html` (Brand tab) | `POST` | `/api/admin/brands` | `ROLE_ADMIN` | `{ name, description?, logoUrl? }` | `ApiResponse<BrandResponse>` |
| `admin/inventory.html` | `GET` | `/api/admin/inventory` | `ROLE_ADMIN` | Query `threshold` (default `10`), `page`, `size` | `ApiResponse<ProductResponse[]>` |
| `admin/inventory.html`, `admin/products.html` | `PATCH` | `/api/admin/inventory/{id}` | `ROLE_ADMIN` | `{ quantityChange (delta), reason }` | `ApiResponse<ProductResponse>` |
| `admin/customers.html` | `GET` | `/api/admin/customers` | `ROLE_ADMIN` | `page`, `size`, `sort` | `ApiResponse<Page<CustomerAdminResponse>>` |
| `admin/customers.html` | `PATCH` | `/api/admin/customers/{id}/status` | `ROLE_ADMIN` | `{ active: boolean }` | `ApiResponse<CustomerAdminResponse>` |
| Admin provisioning | `POST` | `/api/admin/users/admin` | `ROLE_ADMIN` | `{ fullName, email, phoneNumber, password }` | `ApiResponse<RegisterResponse>` |
| `admin/orders.html`, `admin/dashboard.html`, `admin/payments.html`, `admin/returns.html`, `admin/deliveries.html` | `GET` | `/api/admin/orders` | `ROLE_ADMIN` | `page`, `size`, `sort` | `ApiResponse<Page<OrderResponse>>` |
| `admin/orders.html` | `GET` | `/api/admin/orders/{id}` | `ROLE_ADMIN` | Path `id` | `ApiResponse<OrderResponse>` |
| `admin/orders.html`, `admin/returns.html` | `PATCH` | `/api/admin/orders/{id}/status` | `ROLE_ADMIN` | `{ status, comment? }` (`OrderStatus` enum) | `ApiResponse<OrderResponse>` |
| `admin/orders.html`, `admin/deliveries.html` | `POST` | `/api/admin/shipments` | `ROLE_ADMIN` | `{ orderId, carrierName?, estimatedDeliveryDays? }` | `ApiResponse<ShipmentResponse>` |
| `admin/deliveries.html` | `PATCH` | `/api/admin/shipments/{id}/status` | `ROLE_ADMIN` | `{ status, location, description? }` (`ShipmentStatus` enum) | `ApiResponse<ShipmentResponse>` |
| `admin/complaints.html` | `GET` | `/api/admin/complaints` | `ROLE_ADMIN` | Query `status?`, `page`, `size`, `sort` | `ApiResponse<Page<ComplaintResponse>>` |
| `admin/complaints.html` | `PATCH` | `/api/admin/complaints/{id}/status` | `ROLE_ADMIN` | `{ status }` (`OPEN, IN_PROGRESS, WAITING_FOR_CUSTOMER, RESOLVED, CLOSED`) | `ApiResponse<ComplaintResponse>` |
| `admin/complaints.html` | `POST` | `/api/admin/complaints/{id}/messages` | `ROLE_ADMIN` | `{ message }` | `ApiResponse<ComplaintResponse>` |
| Coupons (admin) | `GET` / `POST` / `PATCH` | `/api/admin/coupons`, `/api/admin/coupons/{id}/status` | `ROLE_ADMIN` | `CouponCreateRequest` / `{ active }` | `ApiResponse<CouponResponse[]>` / `ApiResponse<CouponResponse>` |

---

## 11. Backend Features Not Implemented / Explicitly Pending

These existing frontend screens or features do **not** have dedicated backend REST endpoints in `smartbuy_backend` yet and are handled honestly without fake data:
1. **Online Payments (Razorpay):** Disabled in backend (`PaymentException`: `onlinePaymentEnabled: false`). Checkout defaults to and uses `COD`.
2. **OTP Verification:** Postponed (`phoneVerified: false`). Local testing uses `POST /api/auth/dev/activate` in `dev` profile only when the tester supplies the `DEV_ACTIVATION_KEY`.
3. **Dedicated Admin Return Request Approval Endpoint:** `POST /api/orders/{id}/returns` sets order status to `RETURN_REQUESTED`; `admin/returns.html` displays `RETURN_REQUESTED`/`RETURNED` orders from `GET /api/admin/orders` and updates status via `PATCH /api/admin/orders/{id}/status` (`RETURNED` / `DELIVERED`), while noting dedicated `ReturnRequest` entity refund endpoints are pending.
4. **Admin Review Moderation, Notification Broadcast, Store Settings, Chatbot RAG Admin Endpoints:** No backend endpoints exist for `/api/admin/reviews`, `/api/admin/notifications`, `/api/admin/settings`, or `/api/admin/chatbot/**` — those admin views display honest "backend endpoint not implemented" status banners rather than faking operations.
