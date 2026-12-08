# SmartBuy AI — AI-Based E-Commerce Product Recommendation and Order Management System

SmartBuy AI is a containerized full-stack e-commerce platform combining a responsive HTML5/CSS3/Vanilla JS customer storefront and Admin Operations Portal (`frontend/`) with a Java 21 / Spring Boot 3.5 REST API (`src/`), MySQL 8.0 persistence managed by Flyway, Nginx reverse proxy routing, JWT authentication, an in-process Hybrid AI Recommendation Engine, and Prometheus/Grafana observability.

- **GitHub Repository:** `https://github.com/thammanenikiran/smartbuy_ai`
- **GitHub Pages Static Frontend:** `https://thammanenikiran.github.io/smartbuy_ai/` *(Static storefront preview only — GitHub Pages cannot run Java/Spring Boot, MySQL, Docker Compose, or Grafana; live catalog, auth, orders, and AI recommendations require a deployed HTTPS backend.)*

---

## 1. Architecture

```text
  Browser Client (http://localhost)
          │
          ▼
┌──────────────────────────────────────────────────────────┐
│ smartbuy-frontend (Nginx 1.27 Alpine) — Port 80 ONLY     │
│  ├─ Static HTML / CSS / JS Storefront & Admin UI         │
│  ├─ /api/*            ──► proxy_pass http://backend:8080 │
│  ├─ /actuator/health  ──► proxy_pass http://backend:8080 │
│  └─ /actuator/* (other) ► 404 Blocked                    │
└──────────────────────────────────────────────────────────┘
          │  Private Docker Bridge Network (smartbuy-net)
          ▼
┌──────────────────────────────────────────────────────────┐
│ smartbuy-backend (Eclipse Temurin 21 JRE) — Internal 8080│
│  ├─ Spring Security 6 + JWT Auth + Correlation Filter    │
│  ├─ Hybrid AI Recommendation Engine + ConcurrentMapCache │
│  ├─ HikariCP Pool + Spring Data JPA (ddl-auto=validate)  │
│  └─ Flyway Migrations (V1__init, V2__indexes, V3__email) │
└──────────────────────────────────────────────────────────┘
          │  Private Docker Bridge Network (smartbuy-net)
          ▼
┌──────────────────────────────────────────────────────────┐
│ smartbuy-mysql (MySQL 8.0.46) — Internal 3306 ONLY       │
│  └─ Persistent Volume: mysql_data:/var/lib/mysql         │
└──────────────────────────────────────────────────────────┘
```

- **Network Isolation:** Only Nginx port `80` (`FRONTEND_PORT`) is bound to the host. `smartbuy-mysql` (`3306`) and `smartbuy-backend` (`8080`) do not expose public host ports.
- **Repository Layout:**
  - `src/` — Java 21 Spring Boot backend, domain entities, Flyway SQL migrations, security filters, and unit/integration tests
  - `frontend/` — Storefront HTML/CSS/JS, Admin Operations Portal (`frontend/admin/`), `nginx.conf`, and `Dockerfile`
  - `e2e-tests/` — Playwright Chromium end-to-end, AI, security, responsive audit, and load-matrix benchmarks
  - `.github/workflows/ci.yml` — Automated CI/CD pipeline (secret hygiene, Java 21 build & verify, isolated MySQL Playwright E2E, clean-checkout Docker Compose build)
  - `docs/` — Architecture, API, database schema, security, testing, and deployment guides

---

## 2. Technology Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot `3.5.16`, Spring Security `6.5.11`, JJWT `0.12.6`, Spring Data JPA, Hibernate ORM `6.6.53`, HikariCP `6.3.3`, SpringDoc OpenAPI `2.8.16`, Spring Actuator + Micrometer |
| **Database & Migrations** | MySQL `8.0.46`, Flyway `11.7.2` (H2 `2.3.232` MySQL-mode for isolated Maven tests) |
| **Frontend & Proxy** | HTML5, CSS3, Bootstrap Icons, Vanilla ES6+ JavaScript (`Fetch API`), Chart.js, Nginx `1.27-alpine` |
| **Containers & CI/CD** | Docker multi-stage Java 21 build (`maven:3.9-eclipse-temurin-21-alpine` -> `eclipse-temurin:21-jre-alpine`), Docker Compose, GitHub Actions, GitHub Container Registry (GHCR), GitHub Pages |
| **Monitoring & Analytics** | Prometheus `v2.55.1`, Grafana `11.4.0`, cAdvisor `v0.49.1`, Spring Boot Actuator + Micrometer metrics, automated backup observability |
| **Testing** | JUnit 5, Mockito, Spring MockMvc, Playwright + Chromium E2E suites |

---

## 3. Main Features & Application Modules

1. **Authentication & Security (`com.smartbuy.security`, `AuthService`):**
   - Stateless JWT access tokens + SHA-256 hashed refresh token rotation (`POST /api/auth/refresh`), BCrypt password hashing, bounded brute-force `LoginRateLimiter` (`MAX_TRACKED_KEYS = 10_000`), `RequestCorrelationFilter` (`X-Correlation-ID` Slf4j MDC), and strict `CUSTOMER` vs `ADMIN` RBAC.
   - Local development (`SPRING_PROFILES_ACTIVE=dev`) enables direct customer registration and login without OTP while preserving `phoneVerified = false` and `emailVerified = false`. Production (`prod`) strictly disables registration auto-activation bypass.
2. **Customer Functionality (`frontend/*.html`, `frontend/js/pages/`):**
   - Product catalog search (350ms debounced), category/brand/price/rating filtering, sorting, product comparison (`compare.html`), customer reviews, wishlist, persistent shopping cart, promotional coupons, saved delivery addresses, **Cash on Delivery (`COD`)** checkout, order history, order cancellation, delivery tracking (`tracking.html`), return requests, complaint tickets, and support chatbot.
3. **Administrator Functionality (`frontend/admin/*.html`):**
   - Protected `ROLE_ADMIN` dashboard (`dashboard.html`), product CRUD, image upload & archival, category/brand management, warehouse inventory adjustments, order status transitions, shipment tracking (`SBX-...`), customer activation/deactivation (`POST /api/admin/customers/activate-pending`, `PATCH /api/admin/customers/{id}/status`), complaint replies, sales/customer/delivery/AI recommendation analytics, and audit logs.
4. **Order Management & Delivery Tracking:**
   - Server-computed totals, coupon validation, transactional stock reservation and restoration on cancellation, state-guarded order status transitions, shipment creation with tracking numbers (`SBX-...`), delivery status timelines, and return/complaint workflows.
5. **Monitoring & Analytics (`monitoring/`):**
   - Optional `--profile monitoring` stack launches **Prometheus**, **Grafana**, **cAdvisor**, and **backup-metrics** bound to `127.0.0.1` by default, scraping authenticated `/actuator/prometheus` backend metrics, JVM/HikariCP/HTTP telemetry, AI recommendation counters, container CPU/memory stats, and database backup health (`backup.prom`).
6. **Database & Caching Layer (`V1`–`V4`, `@EnableCaching`):**
   - `ConcurrentMapCacheManager` caching for categories, brands, trending products, and similar products with write-path `@CacheEvict`, `@EntityGraph`, `@BatchSize(size = 50)`, SQL aggregate counts, and V2 performance indexes.

---

## 4. AI Recommendation Methodology

Implemented natively in Java (`com.smartbuy.recommendation`):
1. **Content-Based Filtering (`ContentBasedRecommender.java`, `CosineSimilarity.java`):**
   - Sparse weighted feature vectors built from Category (`3.0`), Brand (`2.0`), Tags (`1.5`), Price Bucket (`1.0` across budget/mid/premium/luxury), and Product Name tokens (`1.0` each), cached per `(productId, updatedAt)` and scored via Cosine Similarity.
2. **Collaborative Filtering (`UserInteractionRepository.java`):**
   - Aggregates real customer signals from `user_interactions` with implicit weights: `REC_IMPRESSION (0.1)`, `VIEW (1.0)`, `SEARCH (1.5)`, `REC_CLICK (2.0)`, `WISHLIST (3.0)`, `REVIEW (3.0)`, `CART (4.0)`, `PURCHASE (5.0)`, normalized over co-interacted items.
3. **Hybrid Scoring Formula (`RecommendationScoringConfig.java`):**
   $$\text{Score} = 0.40 \cdot \text{ContentSim} + 0.35 \cdot \text{CollabSim} + 0.15 \cdot \text{Popularity} + 0.10 \cdot e^{-0.01 \cdot \text{daysOld}}$$
4. **Cold-Start & Stock Guarantees:** New users match `customer_preferences` preferred categories first and fall back to active trending catalog items; out-of-stock (`availableStock <= 0`), inactive, and archived products are excluded. Live CTR/conversion metrics are tracked via `recommendation_feedback` and Micrometer (`smartbuy.recommendations.served`). See [RECOMMENDATION_ENGINE.md](docs/RECOMMENDATION_ENGINE.md).

---

## 5. Prerequisites

- **Docker Engine & Docker Compose** (e.g., Docker Desktop on Windows/WSL2 or Linux Docker Engine v24+ & Compose v2+)
- **For local non-Docker builds/tests:** JDK 21 (or compatible Maven runtime compiling `--release 21`), Maven 3.9+, Node.js 20+ (Playwright E2E tests)

---

## 6. Docker Setup & Running From a Clean Checkout

1. **Clone the repository** and copy the environment template:
   ```bash
   cp .env.example .env
   ```
2. **Generate strong unique secrets** into `.env` (never commit `.env`):
   - `DB_PASSWORD` & `MYSQL_ROOT_PASSWORD` (distinct strong passwords; `smartbuy-backend` connects as least-privilege `DB_USERNAME=smartbuy_app`)
   - `JWT_SECRET` (Base64-encoded >=256-bit random key)
   - `ADMIN_BOOTSTRAP_PASSWORD` (for first-boot initial `ROLE_ADMIN` provisioning)
   - Set `SPRING_PROFILES_ACTIVE=dev`, `AUTH_AUTO_ACTIVATE_ON_REGISTER=true`, `OTP_ENABLED=false`, `DEV_ACTIVATE_PENDING_CUSTOMERS=true` for local direct-registration development, **or** use `SPRING_PROFILES_ACTIVE=prod` and `AUTH_AUTO_ACTIVATE_ON_REGISTER=false` for production hardening.
3. **Build and launch all three services in a single command:**
   ```bash
   docker compose up -d --build
   ```
   *(Or force local dev overrides explicitly using: `docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d --build`)*
4. **Access the application:**
   - **Customer Storefront:** `http://localhost/index.html`
   - **Admin Portal:** `http://localhost/admin/dashboard.html`
   - **API Health (proxied):** `http://localhost/api/v1/health`
   - **Actuator Health (proxied):** `http://localhost/actuator/health`
   - **Container Logs & Health:** `docker compose ps` / `docker compose logs -f`

---

## 7. Environment Configuration Reference (`.env.example`)

| Variable | Default / Template | Purpose |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` (`dev` via override) | Active profile (`prod` disables Swagger UI and enforces `auto-activate-on-register=false`) |
| `FRONTEND_PORT` | `80` | Host port mapped to Nginx container port `80` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `mysql` / `3306` / `smartbuy_db` | Internal Docker MySQL hostname, port, and database |
| `DB_USERNAME` / `DB_PASSWORD` | `smartbuy_app` / `<secret>` | Least-privilege MySQL application credentials |
| `MYSQL_ROOT_PASSWORD` | `<secret>` | MySQL container root password (isolated from `DB_PASSWORD`) |
| `JWT_SECRET` | `<Base64 256-bit+ secret>` | HMAC signing key for JWT access tokens |
| `ADMIN_BOOTSTRAP_EMAIL` / `PASSWORD` / `PHONE` | `admin@smartbuy.ai` / `<secret>` | One-time initial `ROLE_ADMIN` creation when `countByRole(ADMIN) == 0` |
| `AUTH_AUTO_ACTIVATE_ON_REGISTER` | `false` | Permits immediate login on registration **only** when `dev` is active without `prod` |
| `OTP_ENABLED` | `false` | Master switch for future OTP enforcement |
| `DEV_ACTIVATE_PENDING_CUSTOMERS` | `false` | Enables `DevPendingCustomerActivationRunner` in `dev` profile only |
| `FRONTEND_ALLOWED_ORIGINS` | `http://localhost,http://127.0.0.1,...` | Strict CORS allowlist for browser origins |
| `RAZORPAY_KEY_ID` / `SECRET` / `WEBHOOK_SECRET` | *(empty)* | Online payment gateway credentials (disabled until configured) |

---

## 8. Database Migration Process (Flyway)

Schema evolution is strictly managed by **Flyway** (`classpath:db/migration`) paired with Hibernate `spring.jpa.hibernate.ddl-auto=validate`:

1. **Migration Scripts (`src/main/resources/db/migration/`):**
   - `V1__init_schema.sql`: Creates all 34 normalized InnoDB tables (`users`, `refresh_tokens`, `products`, `orders`, `payments`, `shipments`, `user_interactions`, `audit_logs`, etc.) with `utf8mb4` encoding, foreign keys, and baseline indexes.
   - `V2__performance_indexes.sql`: Adds 12 composite/covering indexes for catalog filtering, trending queries, image ordering, interaction matrix lookups, order history sorting, and analytics counts.
   - `V3__add_email_verified_column.sql`: Adds `email_verified BIT(1) NOT NULL DEFAULT 0` to `users` without modifying existing customer records.
   - `V4__catalog_enrichment_fields.sql`: Adds catalog enrichment fields (`draft_status`, `source_image_url`, etc.) for idempotent catalog management.
2. **Startup Execution Order:**
   - `spring.flyway.baseline-on-migrate=true` (`baseline-version=0`) applies pending SQL migrations automatically on backend boot before JPA `EntityManagerFactory` validates schema alignment (`ddl-auto=validate`).
   - Application fails startup immediately if a migration checksum mismatches or an entity field lacks its schema column.
3. **Adding Future Migrations:** Create an immutable sequential file `V5__<description>.sql` (never edit previously applied `V1`–`V4` files) and verify against an isolated MySQL test instance before deployment. See [DATABASE_SCHEMA.md](docs/DATABASE_SCHEMA.md).

---

## 9. API Documentation

- **Full REST Specification:** [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md)
- **Frontend API Mapping:** [API_MAPPING.md](API_MAPPING.md)
- **Postman Collection & Environment:** [SmartBuy_AI_API.postman_collection.json](docs/SmartBuy_AI_API.postman_collection.json), [SmartBuy_AI_Env.postman_environment.json](docs/SmartBuy_AI_Env.postman_environment.json)
- **Interactive Swagger UI (`dev` profile direct port only):** `http://localhost:8080/swagger-ui.html` (disabled in `prod` and not exposed through Nginx proxy).

---

## 10. Testing & CI/CD

### Backend Unit & Spring Boot Integration Suite (`71` tests, isolated H2 MySQL-mode)
```bash
mvn -B clean verify
```

### Playwright Full-Stack Chromium E2E Suite (`7` specs)
- **Default isolated H2 mode:**
  ```bash
  cd e2e-tests
  npm ci
  npx playwright test --reporter=list
  ```
- **Isolated Docker MySQL 8.0 mode:** Set `E2E_USE_MYSQL=true`, `DB_HOST`, `DB_PORT`, `DB_NAME=smartbuy_test_db`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` (never `smartbuy_db`), then run `npx playwright test --reporter=list`.
- **GitHub Actions CI/CD:**
  - [.github/workflows/ci.yml](.github/workflows/ci.yml): Frontend validation, Java 21 Maven compile/unit/integration tests, isolated MySQL Playwright E2E tests, Trivy secret/misconfig scan, and Docker image build validation.
  - [.github/workflows/docker-build.yml](.github/workflows/docker-build.yml): Isolated Docker Compose smoke verification and publishing of `ghcr.io/thammanenikiran/smartbuy_ai-backend` and `ghcr.io/thammanenikiran/smartbuy_ai-frontend` to GitHub Container Registry.
  - [.github/workflows/deploy-pages.yml](.github/workflows/deploy-pages.yml): Static frontend deployment to GitHub Pages (`https://thammanenikiran.github.io/smartbuy_ai/`).
  - [.github/workflows/security.yml](.github/workflows/security.yml): Secret hygiene, dependency CVE scanning, and container vulnerability scanning.
  - [.github/workflows/deploy-manual.yml](.github/workflows/deploy-manual.yml): Manual SSH deployment to a cloud host using immutable GHCR image tags (`docker-compose.prod.yml`).

---

## 11. Deployment & Cloud Hosting Guide

### A. Static Frontend (GitHub Pages)
- Deployed automatically from `frontend/` via `.github/workflows/deploy-pages.yml` to `https://thammanenikiran.github.io/smartbuy_ai/`.
- Environment-aware API configuration (`frontend/js/config/api-config.js`) preserves local development behavior while requiring a configured `https://` backend URL on GitHub Pages (via repository variable `BACKEND_API_URL` or `localStorage.setItem("smartbuy_api_base_url", "https://api.yourdomain.com")`). If no backend is deployed, pages show a clear service-unavailable message without fake data.

### B. Full-Stack Backend Hosting Requirements
GitHub Pages serves static files only and **cannot** execute Spring Boot, MySQL, Docker Compose, or Grafana. Full-stack production hosting requires a Linux VPS or cloud container host with:
- Docker Engine v24+ and Docker Compose v2+
- Minimum 2 vCPU / 4 GB RAM (for Spring Boot + MySQL 8.0 + Nginx + optional Prometheus/Grafana)
- HTTPS reverse proxy / TLS termination (e.g., Caddy, Nginx + Certbot, or cloud Load Balancer) forwarding traffic to Nginx (`FRONTEND_PORT`)
- MySQL (`3306`) and backend (`8080`) kept on the private `smartbuy-net` Docker bridge network — never exposed directly to the public internet
- Production `.env` configured with `SPRING_PROFILES_ACTIVE=prod`, strong `DB_PASSWORD`/`MYSQL_ROOT_PASSWORD`/`JWT_SECRET`, and `FRONTEND_ALLOWED_ORIGINS` restricted to your HTTPS domain(s) (e.g., `https://thammanenikiran.github.io,https://yourdomain.com`).

### C. Database & Product Image Migration Procedure
1. Create a verified local backup outside the Git repository:
   ```powershell
   .\scripts\backup-smartbuy.ps1 -BackupDir "C:\Users\kk139\smartbuy_backups" -RetentionDays 7
   ```
2. Securely transfer the generated `smartbuy_db_*.sql.gz`, `smartbuy_images_*.tar.gz`, and `backup_manifest_*.txt` to your cloud server over SCP/SFTP (never commit backups to Git).
3. Restore onto the cloud Docker volumes using `scripts/restore-smartbuy.sh` before starting `docker compose -f docker-compose.prod.yml up -d`.

---

## 12. Current Application Limitations & Future Integrations

- **OTP Verification (Postponed):** `OTP_ENABLED=false`; SMS/Email OTP challenge-verification endpoints are not yet integrated. `phoneVerified` and `emailVerified` remain `false` for all accounts until OTP verification is enabled (`OTP_ENABLED=true`, `AUTH_AUTO_ACTIVATE_ON_REGISTER=false`, `SPRING_PROFILES_ACTIVE=prod`). See [KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md).
- **Online Payments (Disabled):** Razorpay checkout and webhooks remain disabled until live API keys are configured; **Cash on Delivery (`COD`)** handles checkout, order lifecycle, cancellation, and delivery payment sync end-to-end.
- **Single-Node In-Memory Cache & Rate Limiter:** `ConcurrentMapCacheManager` and `LoginRateLimiter` are in-process; horizontal multi-instance scaling will require distributed backing (e.g., Redis).
- **Variants & Admin Return Approvals:** `product_variants` table exists without variant CRUD/selection UI; customers can submit returns (`POST /api/orders/{id}/returns`), while admin return approval workflow endpoints are pending.

---

## 13. Engineering & Verification Reports
- [DOCKER_TEST_REPORT.md](DOCKER_TEST_REPORT.md) | [SECURITY_HARDENING_REPORT.md](SECURITY_HARDENING_REPORT.md) | [DATABASE_OPTIMIZATION_REPORT.md](DATABASE_OPTIMIZATION_REPORT.md)
- [PERFORMANCE_OPTIMIZATION_REPORT.md](PERFORMANCE_OPTIMIZATION_REPORT.md) | [DEPENDENCY_SECURITY_REPORT.md](DEPENDENCY_SECURITY_REPORT.md) | [REGRESSION_TEST_REPORT.md](REGRESSION_TEST_REPORT.md) | [DEPLOYMENT_READINESS_CHECKLIST.md](DEPLOYMENT_READINESS_CHECKLIST.md)
