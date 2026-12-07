# SmartBuy AI — Security & Authentication Architecture Guide

## 1. Security Overview

SmartBuy AI implements a defense-in-depth security model adhering to OWASP Top 10 guidelines, utilizing **Spring Security 6**, cryptographically signed **JSON Web Tokens (JWT)**, secure **Refresh Token Rotation**, role-based access control (RBAC), and brute-force rate limiting.

---

## 2. Authentication Architecture

```
  Client (Frontend)            JwtAuthenticationFilter           AuthService / DB
        |                                 |                             |
 1.     |--- POST /api/auth/login ------->|                             |
        |    {email, password}            |                             |
        |                                 |--- Authenticate (BCrypt) -->|
        |                                 |<-- User & Roles OK ---------|
        |                                 |--- Generate Access JWT ---->|
        |                                 |--- Generate Refresh Token ->|
        |                                 |    Store SHA-256 in DB      |
        |<-- {accessToken, refreshToken}--|                             |
        |                                 |                             |
 2.     |--- GET /api/orders (Bearer JWT)->|                             |
        |                                 |--- Validate Signature/Exp ->|
        |                                 |--- Set SecurityContext ---->|
        |<-- 200 OK (Orders JSON) --------|                             |
        |                                 |                             |
 3.     |--- POST /api/auth/refresh ----->|                             |
        |    {refreshToken}               |--- Verify Hash in DB ------>|
        |                                 |--- Revoke Old Token ------->|
        |                                 |--- Issue New Pair --------->|
        |<-- {newAccess, newRefresh} -----|                             |
```

---

## 3. Core Security Components

### 3.1. Stateless JWT Access Tokens
- **Algorithm**: HMAC-SHA256 (`HS256`) using a 256-bit secret key configured via `jwt.secret`.
- **Claims**:
  - `sub`: User ID string (`user.getId().toString()`)
  - `email`: User registered email
  - `role`: Spring Security authority (`ROLE_CUSTOMER` or `ROLE_ADMIN`)
  - `iat`: Epoch issuance timestamp
  - `exp`: Epoch expiration timestamp (`jwt.expiration-ms`, default 15 minutes / 900,000 ms)
- **Validation**:
  - Every incoming HTTP request with `Authorization: Bearer <token>` is inspected by [JwtAuthenticationFilter.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/security/JwtAuthenticationFilter.java).
  - Malformed tokens, expired signatures, or forged claims return `401 Unauthorized` without querying the database for every single request.

### 3.2. Refresh Token Rotation & Reuse Detection
- **Raw Token**: Cryptographically random UUID string delivered to the client.
- **Storage**: Never stored in plaintext. The backend calculates `SHA-256(rawToken)` and persists only the 64-character hexadecimal digest in `refresh_tokens.token_hash`.
- **Rotation**:
  - Upon calling `POST /api/auth/refresh`, the presented token is verified against the database.
  - If valid and not expired, the existing token is marked `revoked = true` and `replaced_by_hash = newHash`.
  - A brand-new refresh token and access token are issued.
- **Reuse Detection (Theft Mitigation)**:
  - If an incoming request presents an already revoked refresh token, the system recognizes a token reuse/theft event.
  - All refresh tokens belonging to that user are immediately revoked, invalidating all sessions across all devices, and an audit warning is logged.

### 3.3. Password Security
- Passwords are encrypted using **BCrypt** (`PasswordEncoder` with standard strength factor 10).
- Passwords must be at least 8 characters long and contain at least one uppercase letter, one lowercase letter, one digit, and one special character.
- Plaintext passwords never appear in logs, response payloads, or audit records.

### 3.4. Login Brute-Force Rate Limiting
- Handled in-memory by [LoginRateLimiter.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/security/LoginRateLimiter.java).
- Tracks failed login attempts per client IP and email.
- **Policy**: Maximum 5 failed attempts within a 15-minute sliding window.
- Exceeding the threshold returns `429 Too Many Requests` (`"Account temporarily locked due to too many failed login attempts. Please try again after 15 minutes."`).
- Successful logins reset the counter for that credential.

---

## 4. Role-Based Access Control (RBAC)

The system defines two primary roles:

| Role | Description | Accessible Endpoints |
| :--- | :--- | :--- |
| `ROLE_CUSTOMER` | Standard verified customer account | `/api/customer/**`, `/api/cart/**`, `/api/orders/**`, `/api/payments/**`, `/api/delivery/customer/**`, `/api/recommendations/**`, `/api/complaints/**` |
| `ROLE_ADMIN` | Store operator / system administrator | `/api/admin/**`, `/api/analytics/**`, `/api/complaints/admin/**`, and management operations across all catalog and fulfillment APIs |

### Public Endpoints (PermitAll):
- `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/refresh`
- `GET /api/products/**`, `GET /api/categories/**`, `GET /api/brands/**`
- `GET /swagger-ui/**`, `GET /v3/api-docs/**`, `GET /actuator/health`

---

## 5. Development Mode Direct Registration vs. Production Verification

In production (`SPRING_PROFILES_ACTIVE=prod`), OTP/account verification is enforced (`app.auth.auto-activate-on-register=false`), and `/api/auth/dev/**` is explicitly denied. Because external telecom/email OTP providers are postponed:

1. **Local Development (`SPRING_PROFILES_ACTIVE=dev`)**: When `AUTH_AUTO_ACTIVATE_ON_REGISTER=true` and `OTP_ENABLED=false`, newly registered `CUSTOMER` accounts receive `active = true` so local developers can sign in immediately while keeping `phoneVerified = false` and `emailVerified = false`.
2. **Existing Pending Test Accounts**: In local dev, `DevPendingCustomerActivationRunner` (`app.dev.activate-pending-customers=true`) or `POST /api/admin/customers/activate-pending` (`ROLE_ADMIN`) activates pending customer accounts without setting `phoneVerified` or `emailVerified` to `true`.
3. **Production Safeguard**: `AuthService` rejects auto-activation whenever `prod` profile is active, even if environment flags are misconfigured.

---

## 6. Secure CORS Configuration

Configured in [SecurityConfig.java](file:///c:/Users/kk139/smartbuy_backend/src/main/java/com/smartbuy/config/SecurityConfig.java):
- **Allowed Origins**: Configurable via `FRONTEND_ALLOWED_ORIGINS` (supports Nginx reverse proxy origins `http://localhost`, `http://127.0.0.1` and dev ports).
- **Allowed Methods**: `GET`, `POST`, `PUT`, `DELETE`, `PATCH`, `OPTIONS`.
- **Allowed Headers**: `Authorization`, `Content-Type`, `Accept`, `X-Requested-With`, `Origin`, `X-Idempotency-Key`, `X-Correlation-ID`.
- **Exposed Headers**: `Authorization`, `X-Correlation-ID`.
- **Credentials**: `true`.
- **Max Age**: 3600 seconds.
