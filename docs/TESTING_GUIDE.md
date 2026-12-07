# SmartBuy AI — Testing & Verification Guide

## 1. Overview of Test Architecture

The testing suite for SmartBuy AI incorporates:
- **Unit Testing**: Tests domain entities, calculation utilities (`BigDecimal` pricing), algorithms (Cosine similarity, hybrid scoring), and token hashing.
- **Service Layer Mocking**: Validates business logic, state machines (`OrderStateValidator`), and repository interactions via Mockito.
- **Security & Controller WebMvcTest**: Tests JWT authentication filters, rate limiting, access control boundaries (`ROLE_CUSTOMER` vs `ROLE_ADMIN`), and validation handlers.

All tests utilize **JUnit 5 (Jupiter)** and **Spring Security Test**.

---

## 2. Executing Tests via Maven

Execute the full suite using the configured Maven wrapper or binary:

```powershell
& "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" clean test
```

To run a specific test class:
```powershell
& "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" test -Dtest=OrderServiceImplTest
```

---

## 3. Test Suite Inventory

| Test Class | Focus / SUT | Type | Coverage Areas |
| :--- | :--- | :--- | :--- |
| `AuthServiceTest` | `AuthServiceImpl` | Unit / Mockito | Registration, login with BCrypt, refresh token issuance, rate limit triggers |
| `JwtServiceTest` | `JwtService` | Unit | Key generation, claims extraction, token expiration validation |
| `RefreshTokenServiceTest` | `RefreshTokenService` | Unit / Mockito | SHA-256 token hashing, token rotation, reuse detection revocation |
| `CustomerServiceTest` | `CustomerServiceImpl` | Unit / Mockito | Profile update, address creation, default address exclusivity |
| `CosineSimilarityTest` | `CosineSimilarity` | Unit | Vector dot product, normalization, zero-vector handling, identical vectors |
| `RecommendationServiceTest` | `RecommendationServiceImpl` | Unit / Mockito | Content-based similarity, hybrid weighted score, cold-start fallback |
| `CartServiceTest` | `CartServiceImpl` | Unit / Mockito | Add item, quantity increment, coupon validation, price totals |
| `OrderStateValidatorTest` | `OrderStateValidator` | Unit | State transition matrix, terminal states (`DELIVERED`, `CANCELLED`) |
| `OrderServiceImplTest` | `OrderServiceImpl` | Unit / Mockito | Checkout flow, address snapshot freezing, stock reservation, status transitions |

---

## 4. Key Assertions & Business Invariants

### 4.1. BigDecimal Precision & Half-Up Rounding
All monetary calculations assert exactness down to the cent:
- `Order.subtotal = sum(unitPrice * quantity)`
- `Order.totalAmount = subtotal - discountAmount + shippingFee + taxAmount`
- `RoundingMode.HALF_UP` ensures `0.005` rounds to `0.01`.

### 4.2. Security & Token Tampering
- Tokens signed with an altered secret or tampered header/payload throw `SignatureException` or `MalformedJwtException` and return `401 Unauthorized`.
- Expired tokens fail validation without exceptions escaping to unhandled 500 error pages.

### 4.3. Order Immutability
- Tests assert that editing an address in `AddressRepository` does not mutate `order.deliveryAddressSnapshot` of an existing confirmed order.
