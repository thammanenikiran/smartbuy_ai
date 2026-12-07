# SmartBuy AI Production Deployment Readiness Checklist

## 1. Go / No-Go Release Status: **CONDITIONAL GO**
Application code, security headers, caching, database index migrations, Java 21 packaging, and automated H2 regression tests (`69` backend tests + `7` Playwright specs) are ready. **One external verification blocker** remains before production cutover: live MySQL Flyway migration (`V2__performance_indexes.sql`) verification with real `DB_PASSWORD`.

---

## 2. Mandatory Environment Variables (`application.properties` / `docker-compose.yml`)
Ensure all required runtime environment variables are provisioned securely via secret manager / deployment environment (never hardcoded):

| Variable | Requirement | Notes / Production Value |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | **REQUIRED** | Set to `prod` (disables `dev` activation endpoint, disables Swagger/OpenAPI, limits Actuator to `/actuator/health` with `show-details=never`, sets `ddl-auto=validate`) |
| `JWT_SECRET` | **REQUIRED** | Base64-encoded HMAC secret (min 256-bit) |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | **REQUIRED** | Production MySQL 8.0 host, port (`3306`), schema (`smartbuy_db`) |
| `DB_USERNAME`, `DB_PASSWORD` | **REQUIRED** | Dedicated least-privilege MySQL user + secret password |
| `FRONTEND_ALLOWED_ORIGINS` | **REQUIRED** | Comma-separated exact HTTPS origin(s) of deployed frontend (do not include localhost in prod) |
| `ADMIN_BOOTSTRAP_EMAIL` / `PASSWORD` / `PHONE` | **OPTIONAL (First Boot Only)** | Used only for initial admin provisioning; clear or rotate after initial bootstrap |
| `JWT_ACCESS_EXPIRATION` / `JWT_REFRESH_EXPIRATION` | **OPTIONAL** | Defaults: `3600000` (1h) / `604800000` (7d) |

---

## 3. Pre-Cutover Verification Checklist

### Passed in Verification Suite
- [x] **Java 21 Compilation & Fat JAR Packaging:** `mvn clean verify` compiled with `--release 21` and built `target/smartbuy-backend-0.0.1-SNAPSHOT.jar` (`Spring Boot 3.5.16`).
- [x] **Automated Regression Suite:** 69/69 JUnit/MockMvc/SpringBootTest tests + 7/7 Playwright Chromium E2E tests passed.
- [x] **Dependency CVE Resolution:** `spring-boot-starter-parent:3.5.16`, `spring-security-core:6.5.11`, `tomcat-embed-core:10.1.55`, `springdoc-openapi-starter-webmvc-ui:2.8.16`, `commons-lang3:3.18.0` (`CVE-2025-48924` mitigated), `npm audit`: 0 vulnerabilities.
- [x] **Security Headers & RBAC:** `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `Permissions-Policy`, `Content-Security-Policy`, `X-Correlation-ID` sanitization, and `/actuator/metrics` `ADMIN` protection verified.
- [x] **Dev Endpoints Disabled in Prod:** `SecurityProdProfileIntegrationTest` verified `/api/auth/dev/activate` is unavailable in `prod`.
- [x] **Container Build Configuration:** `Dockerfile` targets `eclipse-temurin:21`, runs as non-root user `smartbuy`, exposes port `8080`, configures G1GC and `/actuator/health` `HEALTHCHECK`.

### Required Before Production Traffic Cutover
- [ ] **Live MySQL Flyway Migration & Validation (BLOCKER):** Backup production `smartbuy_db` first, then start Spring Boot against staging/production MySQL 8.0 with `DB_PASSWORD` set to verify `V1__init_schema.sql` baseline/history compatibility and clean execution of `V2__performance_indexes.sql`.
- [ ] **Live MySQL `EXPLAIN` Spot-Check:** Run `EXPLAIN` on catalog filter, recommendation interaction, and order history queries against staging MySQL dataset to confirm index usage (`idx_products_catalog_rating`, `idx_interactions_prod_user`, `idx_orders_user_created`).
- [ ] **HTTPS / TLS Termination:** Front the Spring Boot service (or Nginx/reverse proxy) with TLS certificates and HSTS headers at ingress.
- [ ] **Container Smoke Test:** Run `docker compose up --build` in staging environment with production env vars and verify `GET /actuator/health` returns `{"status":"UP"}` while `GET /actuator/metrics` and `/swagger-ui.html` are blocked/disabled in `prod`.
