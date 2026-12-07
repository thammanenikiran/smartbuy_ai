# SmartBuy AI — Known Limitations & Pending Functionality

## 1. Postponed External Integrations

### 1.1. SMS & Email OTP Verification Providers (Temporarily Postponed)
- **Current State:** External SMS/Email OTP providers are intentionally postponed and disabled (`app.otp.enabled=false`).
- **Database & Entity Architecture Preserved:** The `users` table and `User` entity keep account activation (`active`) separate from `phone_verified` (`phoneVerified`) and `email_verified` (`emailVerified`, added via `V3__add_email_verified_column.sql`).
- **Local Development Behavior (`SPRING_PROFILES_ACTIVE=dev`):** When `dev` profile is active, `app.auth.auto-activate-on-register=true`, and `app.otp.enabled=false`, `POST /api/auth/register` creates `ROLE_CUSTOMER` accounts with `active = true`, `phoneVerified = false`, `emailVerified = false` so local developers and testers can log in immediately without OTP or `DEV_ACTIVATION_KEY`. Legacy `/api/auth/dev/**` endpoints are disabled (`denyAll()`). Existing pending customer accounts in local dev can be activated via `DevPendingCustomerActivationRunner` (`app.dev.activate-pending-customers=true`) or `POST /api/admin/customers/activate-pending` (`ROLE_ADMIN`) without marking phone or email as verified.
- **Production Behavior (`SPRING_PROFILES_ACTIVE=prod`):** Auto-activation bypass is blocked (`app.auth.auto-activate-on-register=false`, enforced in both `application-prod.properties` and `AuthService`). New accounts remain `active = false` until verified.
- **Enabling Future OTP Verification:**
  1. Set `OTP_ENABLED=true` and `AUTH_AUTO_ACTIVATE_ON_REGISTER=false` in `.env` / environment configuration (and switch Docker Compose to `SPRING_PROFILES_ACTIVE=prod`).
  2. Integrate an SMS/Email OTP provider (e.g., Twilio / SMTP) with an OTP challenge table/entity storing hashed OTP codes, expiry timestamps, and attempt counters.
  3. Add `/api/auth/otp/send` and `/api/auth/otp/verify` endpoints that set `phoneVerified = true` / `emailVerified = true` and `active = true` upon successful OTP validation.
  4. Re-add an OTP verification step in `Smartbuy_frontend` after registration before redirecting to `login.html`.

### 1.2. Online Payment Gateway (Razorpay Disabled)
- **Current State:** [RazorpayPaymentGateway.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/integration/payment/RazorpayPaymentGateway.java) explicitly disables online payments (`isOnlinePaymentsEnabled() == false`) and throws `PaymentException` on `initiatePayment` and `processRefund` because live server-to-server HTTP integration with Razorpay's Orders/Refunds REST APIs is not yet implemented.
- **Webhook Security:** `POST /api/payments/webhook` fails closed (`PaymentException`) while Razorpay integration is disabled, and uses constant-time `MessageDigest.isEqual` HMAC-SHA256 verification when configured.
- **Working Payment Method:** **Cash on Delivery (`COD`)** is fully implemented end-to-end via `CashOnDeliveryPaymentGateway`, including delivery-time payment completion sync.

---

## 2. Functional & Architectural Scope Limits

- **Product Variants:** The `ProductVariant` entity and `product_variants` database table exist, but variant CRUD endpoints, variant repository, and variant selection in cart/order checkout are not yet implemented.
- **Admin Return Request Processing:** Customers can submit return requests via `POST /api/orders/{id}/returns`, but admin endpoints to list/approve/reject `ReturnRequest` records are not yet exposed.
- **Concurrent Inventory Locking:** `OrderServiceImpl.checkout` checks available stock and reserves inventory inside `@Transactional`, without pessimistic row locking (`PESSIMISTIC_WRITE`) or atomic conditional SQL updates.
- **Rule-Based Support Chatbot:** `ChatbotServiceImpl` routes customer intents (`ORDER_TRACKING`, `RECOMMENDATION`, `CANCELLATION`, `RETURNS`, `COMPLAINT`, `PRODUCT_SEARCH`, `FAQ`) using real MySQL queries rather than an external LLM API.
- **In-Memory Rate Limiter & Single-Node Scaling:** `LoginRateLimiter` tracks failed login attempts by email in an in-memory `ConcurrentHashMap`. Clustered production deployments should migrate rate limiting and caching to Redis.
- **Live MySQL Integration Tests:** Automated tests currently cover unit/service logic (Mockito) and WebMvc security/controller integration (`MockMvc`), while Flyway + `ddl-auto=validate` + MySQL connectivity are verified by booting the packaged JAR against MySQL `8.0.46`.
