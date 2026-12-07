# SmartBuy AI — Implementation Status & Acceptance Matrix

**Last Audited:** 2026-12-03  
**Build & Test Baseline:** `51` automated tests passing (`0` failures, `0` errors), `209` main Java classes, `34` MySQL tables managed by Flyway (`V1__init_schema.sql`) and validated via Hibernate `ddl-auto=validate`.

---

## 1. Module Status Summary

| Module | Code & Schema Status | Verification Status | Notes / Pending Items |
| :--- | :---: | :--- | :--- |
| **Auth & Security Core** | Implemented | Unit + WebMvc Security Tests (`prod` & `dev` profiles) + Live Boot | Hardcoded fallback secrets removed. `DevAuthController` restricted to `dev` profile; public admin provisioning removed in favor of `AdminBootstrapRunner` + `ROLE_ADMIN` `POST /api/admin/users/admin`. |
| **Customer & Wishlist** | Implemented | Unit + Security Integration Tests | Read-only transaction crashes fixed in `getPreferences` & `getWishlist`. |
| **Catalog, Categories, Brands & Reviews** | Implemented (Variants unused) | Unit Tests + Live Boot HTTP Checks | `verifiedPurchase` checks real `DELIVERED` orders. `ProductVariant` APIs pending. |
| **Hybrid AI Recommendations** | Implemented | Unit Tests (`CosineSimilarityTest`, `RecommendationServiceTest`) + Live Boot | Formula: `0.40 * Content + 0.35 * Collab + 0.15 * Popularity + 0.10 * Recency`. Uses real DB products and `user_interactions`. |
| **Cart, Coupons & Orders** | Implemented | Unit Tests (`CartServiceTest`, `OrderServiceTest`) + WebMvc Check | Server-side `BigDecimal`, idempotency ownership check, coupon limit re-validation, `CouponRedemption.orderId` linkage. |
| **Payments & Refunds** | Partial (`COD` Active; Razorpay Disabled) | Unit + WebMvc Tests + Live Boot | `CashOnDeliveryPaymentGateway` operational. `RazorpayPaymentGateway` intentionally disabled until real Razorpay HTTP client integration is built. |
| **Delivery Tracking & Returns** | Implemented (Admin Return API pending) | Unit Tests (`DeliveryServiceImplTest`) | Shipment IDOR fixed; COD delivery syncs `Payment.status = PAID` & deducts stock. |
| **Complaints & Chatbot** | Implemented | Unit Tests (`ComplaintServiceTest`, `ChatbotServiceTest`) | Complaint & chatbot conversation IDORs fixed. Keyword-based chatbot queries real DB records. |
| **Admin Analytics & Audit Logs** | Implemented | WebMvc RBAC Tests (`SecurityProdProfileIntegrationTest`) + Live Boot | All `/api/admin/**` controllers enforce `hasRole('ADMIN')`. |
| **Flyway & Hibernate Validation** | Enabled | Live Boot (`prod` & `dev` profiles on `smartbuy_db`) | `spring.flyway.enabled=true`, `baseline-on-migrate=true`, `ddl-auto=validate`. |
