# SmartBuy AI — REST API Documentation

## 1. General Principles & Base URL

- **Base URL:** `http://localhost:8080`
- **Content Type:** `application/json`
- **Swagger UI (`dev` / non-`prod` only):** `http://localhost:8080/swagger-ui.html`
- **OpenAPI v3 JSON Spec (`dev` / non-`prod` only):** `http://localhost:8080/v3/api-docs`

### Authentication Header
Protected endpoints require a JWT Bearer token:
```http
Authorization: Bearer <token>
```

---

## 2. Health API (`/actuator/health`, `/api/v1/health`)

- `GET /actuator/health` -> `{"status":"UP"}`
- `GET /api/v1/health` -> `{"application":"SmartBuy AI","status":"RUNNING"}`

---

## 3. Authentication API (`/api/auth`)

### 3.1. Register Customer
- **Endpoint:** `POST /api/auth/register` (Public)
- **Validation:** `phoneNumber` must match Indian 10-digit mobile `^[6-9][0-9]{9}$`; `password` 8–72 characters.
- **Request Body:**
```json
{
  "fullName": "John Doe",
  "email": "customer@example.com",
  "phoneNumber": "9876543210",
  "password": "Password123!"
}
```
- **Response (`201 Created`):**
```json
{
  "userId": 1,
  "message": "Registration successful. You can now sign in.",
  "phoneVerified": false,
  "emailVerified": false,
  "active": true
}
```
*(In `prod` or when `OTP_ENABLED=true`, `active` is `false` until verification is completed.)*

### 3.2. Legacy Dev Activation Endpoint (Disabled)
- `/api/auth/dev/**` is explicitly denied across all profiles (`SecurityConfig`). During local development (`SPRING_PROFILES_ACTIVE=dev`, `AUTH_AUTO_ACTIVATE_ON_REGISTER=true`, `OTP_ENABLED=false`), newly registered `CUSTOMER` accounts activate automatically while `phoneVerified` and `emailVerified` stay `false`. Existing pending test customers can be enabled via `DevPendingCustomerActivationRunner` (`app.dev.activate-pending-customers=true`) or `POST /api/admin/customers/activate-pending` (`ROLE_ADMIN`).

### 3.3. Login
- **Endpoint:** `POST /api/auth/login` (Public, rate-limited 5 attempts / 15 min)
- **Request Body:**
```json
{
  "email": "customer@example.com",
  "password": "Password123!"
}
```
- **Response (`200 OK`):**
```json
{
  "userId": 1,
  "fullName": "John Doe",
  "email": "customer@example.com",
  "role": "CUSTOMER",
  "token": "eyJhbGciOiJIUzI1NiIs...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "refreshToken": "..."
}
```

### 3.4. Refresh Access Token / Logout / Change Password
- `POST /api/auth/refresh` -> `{ "refreshToken": "..." }`
- `POST /api/auth/logout` -> `{ "refreshToken": "..." }`
- `POST /api/auth/change-password` (Authenticated) -> `{ "currentPassword": "...", "newPassword": "..." }`

### 3.5. Controlled Admin Provisioning (`ROLE_ADMIN` Only)
- **Endpoint:** `POST /api/admin/users/admin` (Requires `ROLE_ADMIN` Bearer token; initial admin bootstrapped via `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` when no admin exists).
- **Request Body:**
```json
{
  "fullName": "Store Admin",
  "email": "admin2@smartbuy.ai",
  "phoneNumber": "9876543211",
  "password": "StrongAdminPassword123!"
}
```

---

## 4. Customer Profile, Addresses, Preferences & Wishlist (`/api/customers/me`, `/api/wishlist`)

- `GET /api/customers/me`: Get profile (`ROLE_CUSTOMER` / authenticated)
- `PUT /api/customers/me`: Update `fullName`, `phoneNumber`
- `POST /api/customers/me/deactivate`: Self-deactivate account and revoke refresh tokens
- `GET /api/customers/me/addresses`: List addresses
- `POST /api/customers/me/addresses`: Create address (`postalCode` must match 6-digit Indian PIN `^[1-9][0-9]{5}$`, `phoneNumber` `^[6-9][0-9]{9}$`)
  ```json
  {
    "recipientName": "John Doe",
    "phoneNumber": "9876543210",
    "addressLine1": "123 Tech Boulevard",
    "addressLine2": "Suite 400",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560001",
    "country": "India",
    "addressType": "HOME",
    "default": true
  }
  ```
- `PUT /api/customers/me/addresses/{id}` / `DELETE /api/customers/me/addresses/{id}`
- `GET /api/customers/me/preferences` / `PUT /api/customers/me/preferences`
- `GET /api/customers/me/history/search?limit=10` / `POST /api/customers/me/history/search` (`{ "query": "headphones" }`)
- `GET /api/wishlist` / `POST /api/wishlist/items` (`{ "productId": 1 }`) / `DELETE /api/wishlist/items/{id}`

---

## 5. Product Catalog (`/api/products`, `/api/categories`, `/api/brands`)

- `GET /api/products` (Public): Filter params `categoryId`, `brandId`, `minPrice`, `maxPrice`, `minRating`, `inStockOnly`, `page`, `size`, `sort`
- `GET /api/products/search?query=headphones&page=0&size=20` (Public)
- `GET /api/products/{id}` (Public; logs browsing history if authenticated)
- `GET /api/products/{id}/related?limit=6` (Public)
- `GET /api/products/{id}/reviews` (Public)
- `POST /api/products/{id}/reviews` (Authenticated: `{ "rating": 5, "comment": "Great quality" }`)
- `GET /api/categories`, `GET /api/categories/{id}` (Public)
- `GET /api/brands`, `GET /api/brands/{id}` (Public)

---

## 6. Shopping Cart & Coupons (`/api/cart`)

- `GET /api/cart` (Authenticated): Returns `ApiResponse<CartResponse>` (`cartId`, `items`, `totalItems`, `subtotal`, `couponCode`, `couponDiscount`, `deliveryCharge`, `taxAmount`, `finalPayableAmount`)
- `POST /api/cart/items`: `{ "productId": 1, "quantity": 2 }`
- `PUT /api/cart/items/{id}`: `{ "quantity": 3 }`
- `DELETE /api/cart/items/{id}` / `DELETE /api/cart`
- `POST /api/cart/coupon`: `{ "couponCode": "WELCOME10" }`
- `DELETE /api/cart/coupon`

---

## 7. Orders, Payments & Delivery (`/api/orders`, `/api/payments`, `/api/shipments`)

- `POST /api/orders/checkout` (Authenticated, optional header `X-Idempotency-Key`):
  ```json
  {
    "deliveryAddressId": 1,
    "paymentMethod": "COD",
    "idempotencyKey": "e82e2f3e-8f2c-47b7-951f-63a10526e0b0",
    "notes": "Leave at front door"
  }
  ```
  *(Note: Only `COD` / `CASH_ON_DELIVERY` is active; online Razorpay payments return `400 PAYMENT_ERROR` until live integration is implemented.)*
- `GET /api/orders` / `GET /api/orders/{id}` / `POST /api/orders/{id}/cancel` / `POST /api/orders/{id}/returns`
- `POST /api/payments/initiate` (`{ "orderId": 1 }`) — active for `COD`, disabled (`PAYMENT_ERROR`) for Razorpay
- `POST /api/payments/verify` / `POST /api/payments/webhook` (fails closed while Razorpay integration is disabled)
- `GET /api/orders/{id}/tracking` (Owner or `ROLE_ADMIN`)
- `GET /api/shipments/{id}` (Owner or `ROLE_ADMIN`)

---

## 8. AI Recommendations & Interactions (`/api/recommendations`, `/api/interactions`)

- `GET /api/recommendations/personalized?limit=10` (Authenticated)
- `GET /api/recommendations/similar/{productId}?limit=6` (Public)
- `GET /api/recommendations/trending?limit=10` (Public)
- `GET /api/recommendations/frequently-bought-together/{productId}?limit=4` (Public)
- `POST /api/recommendations/feedback` (Authenticated: `{ "productId": 1, "recommendationType": "HYBRID", "action": "CLICK" }`)
- `POST /api/interactions` (Authenticated: `{ "productId": 1, "interactionType": "VIEW", "context": "catalog" }`)

---

## 9. Complaints & Support Chatbot (`/api/complaints`, `/api/chatbot`)

- `POST /api/complaints`: `{ "orderId": 1, "category": "DELIVERY_DELAY", "priority": "HIGH", "title": "Package delayed", "description": "Shipment delayed beyond ETA." }`
- `GET /api/complaints` / `GET /api/complaints/{id}` / `POST /api/complaints/{id}/messages` (`{ "message": "Any update?" }`)
- `POST /api/chatbot/message`: `{ "conversationId": null, "message": "Where is my order?" }`
- `GET /api/chatbot/conversations` / `GET /api/chatbot/conversations/{id}`

---

## 10. Administrator Endpoints (`/api/admin/**`, `ROLE_ADMIN` Required)

- **Users:** `POST /api/admin/users/admin`, `GET /api/admin/customers`, `PATCH /api/admin/customers/{id}/status`, `POST /api/admin/customers/activate-pending`
- **Catalog & Inventory:** `POST/PUT/DELETE /api/admin/products`, `POST /api/admin/products/{id}/restore`, `POST/PUT /api/admin/categories`, `POST /api/admin/brands`, `GET /api/admin/inventory`, `PATCH /api/admin/inventory/{id}`
- **Coupons:** `POST/GET /api/admin/coupons`, `PATCH /api/admin/coupons/{id}/status`
- **Orders & Shipments:** `GET /api/admin/orders`, `GET /api/admin/orders/{id}`, `PATCH /api/admin/orders/{id}/status`, `POST /api/admin/shipments`, `PATCH /api/admin/shipments/{id}/status`
- **Complaints:** `GET /api/admin/complaints`, `PATCH /api/admin/complaints/{id}/status`, `POST /api/admin/complaints/{id}/messages`
- **Analytics & Audit:** `GET /api/admin/dashboard`, `GET /api/admin/analytics/sales`, `GET /api/admin/analytics/customers`, `GET /api/admin/analytics/delivery`, `GET /api/admin/analytics/recommendations`, `GET /api/admin/audit-logs`
