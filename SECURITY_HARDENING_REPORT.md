# SmartBuy AI Security Hardening Report

## 1. Executive Summary
Comprehensive application security hardening was implemented and verified across authentication, RBAC, HTTP security headers, error redaction, rate-limiting memory safety, CORS header exposure, and observability access control. Automated regression tests (`mvn clean verify` — 69 tests across 20 test classes — and Playwright `04-security.spec.js`) passed with zero failures after the final edits.

---

## 2. Authentication, JWT & Credential Hardening
- **JWT Signing & Validation (`JwtService.java`, `JwtAuthenticationFilter.java`):**
  - Signed with HMAC-SHA (`jjwt` `0.12.6`) using Base64 secret injected via `JWT_SECRET` (`app.jwt.secret=${JWT_SECRET}`). Zero hardcoded secrets in main source/config.
  - Access token expiration: configurable via `JWT_ACCESS_EXPIRATION` (`3600000` ms / 1 hour default); refresh token expiration: `JWT_REFRESH_EXPIRATION` (`604800000` ms / 7 days default).
- **Refresh Token Rotation & Revocation (`RefreshTokenService.java`):**
  - Stored hashed (`token_hash VARCHAR(64)` unique) in `refresh_tokens`; rotation marks prior token revoked and issues a new token.
- **Brute-Force & Memory Exhaustion Protection (`LoginRateLimiter.java`):**
  - Preserved per-key login attempt rate limiting across authentication failures and successes.
  - **Hardening Added:** Enforced `MAX_TRACKED_KEYS = 10_000` with expired-entry eviction before rejecting/bounding new map inserts to prevent unbounded `ConcurrentHashMap` heap exhaustion under credential-stuffing or randomized-email spray attacks.
- **Password Hashing & PII Protection:**
  - Verified BCrypt password hashing and existing `SecurityProdProfileIntegrationTest` checks ensuring `dev` activation endpoints (`/api/auth/dev/activate`) remain unavailable in `prod`.

---

## 3. HTTP Security Headers, Correlation & Error Redaction
- **HTTP Security Headers (`SecurityConfig.java`):**
  - `X-Frame-Options: DENY` (`frameOptions(frame -> frame.deny())`)
  - `X-Content-Type-Options: nosniff` (Spring Security default)
  - `Referrer-Policy: strict-origin-when-cross-origin` (`ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN`)
  - `Permissions-Policy: geolocation=(), microphone=(), camera=()`
  - `Content-Security-Policy`: `default-src 'self'` policy directives enforced via `SecurityConfig`, tightened in `prod`.
- **Correlation ID Sanitization (`RequestCorrelationFilter.java`):**
  - Registered `@Order(Ordered.HIGHEST_PRECEDENCE)` filter accepting client-supplied `X-Correlation-ID` only when matching `^[a-zA-Z0-9._-]{1,64}$`; otherwise generates a fresh UUID, populates Slf4j `MDC("correlationId")`, writes `X-Correlation-ID` response header, and clears MDC in `finally` to prevent log-forging/CRLF injection.
- **Error Handling & Message Redaction (`GlobalExceptionHandler.java`):**
  - Synchronized API error `traceId` responses with `MDC.get("correlationId")`.
  - Redacted internal authentication exception details to `"Authentication failed: invalid or missing credentials"` and avoided returning stack traces in error payloads.

---

## 4. Authorization, CORS & Observability Isolation
- **Actuator Endpoint RBAC (`SecurityConfig.java`, `application.properties`, `application-prod.properties`):**
  - Public liveness/health: `/actuator/health` and `/api/v1/health` are `permitAll()`; `management.endpoint.health.show-details=when_authorized` in default config and `never` in `application-prod.properties`.
  - Sensitive metrics (`management.endpoints.web.exposure.include=health,info,metrics`): `/actuator/**` requires `hasRole("ADMIN")`; verified in `SecurityHardeningHeadersIntegrationTest` (`401` anonymous, `403` `CUSTOMER`, `200` `ADMIN`).
  - `prod` profile further narrows Actuator exposure to `health` only and disables Swagger UI / OpenAPI docs (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`).
- **CORS (`SecurityConfig.java`):**
  - Strictly scoped to `FRONTEND_ALLOWED_ORIGINS`; added `X-Correlation-ID` to `allowedHeaders` and `exposedHeaders` so browser clients can correlate failed API requests.

---

## 5. Verification Evidence
- `com.smartbuy.integration.SecurityHardeningHeadersIntegrationTest`: 3/3 passed (`correlationIdLifecycleAndSanitization`, `securityHeadersAreEnforced`, `actuatorRbacProtection`).
- `com.smartbuy.integration.SecurityAndConcurrencyIntegrationTest`: 3/3 passed.
- `com.smartbuy.security.SecurityDevProfileIntegrationTest` (2/2) & `SecurityProdProfileIntegrationTest` (6/6): passed.
- Playwright `specs\04-security.spec.js`: passed in Chromium (Admin RBAC, Invalid/Expired JWT, Cross-Customer Isolation, SQLi, XSS, Price Manipulation, Idempotency & Concurrency).
