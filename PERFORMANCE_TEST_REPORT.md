# SmartBuy AI — Performance Test Report

- **Measurement Timestamp:** `2026-12-06T15:44:25.376Z` (`2026-12-06 21:14:25 +05:30`)
- **Benchmark Harness:** [perf-benchmark.js](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/helpers/perf-benchmark.js) (Node HTTP concurrent worker pool)
- **Measured Data Artifact:** [perf-results.json](file:///c:/Users/kk139/smartbuy_backend/e2e-tests/test-results/perf-results.json)
- **Backend & Database Environment:** Spring Boot 3.5.8 fat JAR (`target/smartbuy-backend-0.0.1-SNAPSHOT.jar`), Java 25.0.1 runtime, isolated H2 database in MySQL compatibility mode (`jdbc:h2:mem:smartbuy_test;MODE=MySQL`), `15` seeded catalog products, `15` concurrent virtual customers.

*(Note: Because MySQL `DB_PASSWORD` was unavailable for live `MYSQL80` execution, these latency measurements reflect Spring Boot + Hibernate + HikariCP + business logic execution on local isolated H2-MySQL-mode. Real network/disk MySQL `smartbuy_test_db` benchmarks should be re-run via `.\scripts\run-fullstack-qa.ps1 -UseMysql`.)*

---

## 1. Measured Latency & Concurrency Results

| Scenario | Requests (`N`) | Concurrency (`C`) | Errors | Throughput (req/s) | Min (ms) | Avg (ms) | p50 (ms) | p95 (ms) | Max (ms) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| Product Catalogue (`GET /api/products?page=0&size=12`) | 100 | 20 | 0 | **75.72** | 10.25 | 258.49 | 215.45 | 582.70 | 711.11 |
| Product Search (`GET /api/products/search?query=Perf`) | 100 | 20 | 0 | **103.19** | 17.56 | 188.92 | 186.82 | 501.73 | 526.53 |
| Customer Login (`POST /api/auth/login`, BCrypt cost 12) | 15 | 5 | 0 | **3.63** | 735.07 | 1345.73 | 1064.55 | 2292.34 | 2292.34 |
| Hybrid Personalized Recommendations (`GET /api/recommendations/personalized`) | 60 | 15 | 0 | **74.02** | 26.35 | 196.71 | 210.15 | 317.62 | 354.33 |
| Concurrent COD Checkout (`POST /api/orders/checkout`, 15 distinct users) | 15 | 15 | 0 | **17.16** | 670.50 | 729.15 | 712.08 | 873.47 | 873.47 |
| High-Concurrency Storefront Burst (Catalogue + Trending) | 200 | 50 | 0 | **109.22** | 74.23 | 404.57 | 367.33 | 578.11 | 897.27 |
| Admin Dashboard & Sales SQL Aggregation | 30 | 5 | 0 | **118.21** | 6.18 | 41.41 | 20.01 | 169.70 | 170.93 |

---

## 2. Bottleneck & Database Query Efficiency Analysis

1. **Zero Failures Under Concurrency:** Across **520** total HTTP requests including a **50-concurrent storefront burst** (`200` requests) and **15 simultaneous transactional checkouts**, error rate remained **0%** (`0` HTTP 5xx, `0` HikariCP pool timeouts, `0` lock timeouts).
2. **Authentication Throughput (`BCrypt(12)`):** `POST /api/auth/login` averaged `1345.73 ms` (p95 `2292.34 ms`) under `C=5` concurrency. This is expected CPU work from intentional `BCryptPasswordEncoder(12)` hashing in `SecurityConfig` (~300–450 ms per single-threaded hash on local CPU, queuing across threads under concurrent login bursts).
3. **Recommendation Engine Scaling Observation:** In `RecommendationServiceImpl.java` (`getPersonalizedRecommendations`, `handleColdStartCustomer`, `getSimilarProducts`), candidate loading currently calls `productRepository.findAll()` and filters in-memory (`isActive() && !isArchived() && availableStock > 0`), and fetches per-interacted product via `productRepository.findById(pId)` inside a loop (`N+1` read pattern). Under the 15-product dataset this achieved `74.02 req/s` (`196.71 ms` avg, `317.62 ms` p95), which is fast for small catalogs, but for catalogs scaling into thousands of SKUs, adding a database-filtered repository query + batch `findAllById()` would prevent O(N) memory scans.
4. **Admin SQL Aggregation:** `/api/admin/dashboard` and `/api/admin/analytics/sales` averaged `41.41 ms` (`p50 = 20.01 ms`, `118.21 req/s`), confirming efficient aggregate SQL execution on small/medium datasets.
5. **HikariCP Pool Sizing:** `application.properties` configures `maximum-pool-size=10` and `minimum-idle=5`, which handled 50 concurrent HTTP requests cleanly (`0` pool exhaustion errors).
