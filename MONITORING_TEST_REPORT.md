# SmartBuy AI — Monitoring, Backup & Recovery Verification Report

## 1. Executive Summary
All local observability, security, backup, isolated recovery, restart recovery, and automated test suites were executed and verified against the running Docker Compose stack (`smartbuy_backend`) without modifying business logic or disturbing existing records in `smartbuy_db` (`products = 7`, `users = 3`, `orders = 1`).

---

## 2. Automated Application & Frontend Tests
| Check | Scope & Outcome |
|---|---|
| Backend Full Build & Test (`mvn -B clean verify`) | **74 tests run, 0 failures, 0 errors, 0 skipped** (`31.362 s`), including [ObservabilityIntegrationTest.java](src/test/java/com/smartbuy/integration/ObservabilityIntegrationTest.java) covering `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, `/actuator/prometheus` security (`401`/`403`/`200`), and zero-PII business metrics |
| Frontend Static Validation (`node scripts/validate-frontend.js`) | **PASSED** (`31 JS files, 10 CSS files, 37 HTML files verified`) |
| Playwright Chromium E2E (`npx playwright test --reporter=list`) | **7 passed (`1.7m`)** across specs `01`–`05` against isolated backend & DB |
| Docker Compose Config Validation | `DEFAULT_COMPOSE=0`, `MONITORING_COMPOSE=0`, `PROD_MONITORING_COMPOSE=0` |

---

## 3. Prometheus & Grafana Verification
- **Public Endpoint Protection:**
  - `GET http://localhost/api/v1/health` -> `200 OK` (`{"application":"SmartBuy AI","status":"RUNNING"}`)
  - `GET http://localhost/actuator/health` -> `200 OK` (`{"status":"UP","groups":["liveness","readiness"]}`)
  - `GET http://localhost/actuator/prometheus` via Nginx port `80` -> **`404`** (blocked from public exposure)
- **Prometheus Scrape Targets (`http://localhost:9090/api/v1/targets`):**
  - `smartbuy-backend` (`http://backend:8080/actuator/prometheus` with Bearer token): **`up`**
  - `cadvisor` (`http://cadvisor:8080/metrics`): **`up`**
  - `prometheus` (`http://localhost:9090/metrics`): **`up`**
- **Verified Live Metric Queries:**
  - `up{job="smartbuy-backend"}` = `1`
  - `sum(jvm_memory_used_bytes{area="heap"})` = `120037456` bytes (~114.5 MiB)
  - `hikaricp_connections_idle` = `6`
  - `sum(smartbuy_catalog_requests_total)` = `1`
  - `sum(smartbuy_recommendations_duration_seconds_count)` = `1`
  - `container_memory_working_set_bytes{id="/docker"}` = `1205260288` (via Prometheus) / `1466351616` (via Grafana datasource proxy)
- **Grafana Verification (`http://127.0.0.1:3001`):**
  - Health API: `{"database":"ok","version":"11.4.0"}`
  - Provisioned Datasource: `Prometheus` (`uid=smartbuy-prometheus`)
  - Provisioned Dashboard: `SmartBuy AI - Observability & SRE Overview` (`uid=smartbuy-observability`, `18` panels/rows)
  - Datasource Proxy PromQL Check: `up{job="smartbuy-backend"}` -> `1`

---

## 4. Database Backup, Isolated Restoration & Data Integrity
Executed [backup-smartbuy.ps1](scripts/backup-smartbuy.ps1) and [restore-isolated.ps1](scripts/restore-isolated.ps1):
- **Backup Output:** Created compressed MySQL dump (`backups/mysql/smartbuy_db_20261207_225023.sql.gz`), persistent image volume archive (`backups/images/smartbuy_images_20261207_225023.tar.gz`), and SHA-256 manifest (`backups/backup_manifest_20261207_225023.txt`) with restricted NTFS permissions (`icacls`) and 14-day retention pruning (`0` expired files pruned).
- **Protected Live DB Safety Guard:** Passing `-TargetDatabase "smartbuy_db"` aborted cleanly (`SAFETY ABORT: Refusing to restore into protected live database 'smartbuy_db'`).
- **Isolated Restoration (`smartbuy_restore_verify`):**
  - `flyway_schema_history` (`success=1`): `3` migrations verified
  - Restored record counts: `products = 7`, `users = 3`, `orders = 1`
  - Product image archive extraction: `0` uploaded image files currently stored (verified clean empty volume archive extraction)
  - Temporary `smartbuy_restore_verify` database dropped after verification
- **Final Live `smartbuy_db` Integrity Check:** `products = 7`, `users = 3`, `orders = 1` (unchanged).

---

## 5. Container Reliability, Toggleability & Monitoring Resource Overhead
- **Restart Recovery Test:** `docker compose restart backend` transitioned `smartbuy-backend` back to **`healthy`** within 20s; `/api/v1/health` returned `RUNNING` and `/actuator/health` returned `UP`.
- **Optional Monitoring Profile Toggle:** Stopping `prometheus`, `grafana`, and `cadvisor` left `smartbuy-mysql`, `smartbuy-backend`, and `smartbuy-frontend` unaffected (`/api/v1/health` -> `RUNNING`). Re-enabling via `docker compose --profile monitoring up -d` restored all 6 containers to `Up (healthy)`.
- **Measured Container Resource Usage (`docker stats --no-stream`):**

| Container | Without Monitoring | With `--profile monitoring` (Configured Limit) |
|---|---|---|
| `smartbuy-mysql` | `0.38%` CPU / `426.8 MiB` | `0.48%` CPU / `375 MiB / 1 GiB` |
| `smartbuy-backend` | `0.14%` CPU / `579.4 MiB` | `0.17%` CPU / `431 MiB / 1 GiB` |
| `smartbuy-frontend` | `0.00%` CPU / `22.66 MiB` | `0.00%` CPU / `20.71 MiB / 256 MiB` |
| `smartbuy-prometheus` | — | `0.00%` CPU / `31.19 MiB / 512 MiB` |
| `smartbuy-grafana` | — | `0.04%` CPU / `60.68 MiB / 384 MiB` |
| `smartbuy-cadvisor` | — | `0.10%` CPU / `27.69 MiB / 256 MiB` |
| **Total Monitoring Overhead** | — | **`~0.14%` CPU / `~119.6 MiB` RAM** |

---

## 6. Known Local Environment Limitations
- **Per-Container cAdvisor Labels on Docker Desktop Windows:** Non-privileged cAdvisor on Windows WSL2 containerd reports aggregate cgroup memory/CPU (`id="/"`, `id="/docker"`) rather than per-container `name="smartbuy-*"` labels; Panel 14 queries both `id="/docker"` and `name=~"smartbuy.*"` so Linux cloud hosts automatically display per-container series too.
- **Bash Scripts & Linux Cron:** [backup-smartbuy.sh](scripts/backup-smartbuy.sh) and [restore-isolated.sh](scripts/restore-isolated.sh) were authored for Linux production VMs alongside the tested PowerShell scripts; live verification on Linux will occur once AWS/Linux deployment begins.
- **Production JSON Logging Profile:** `.env` locally runs `SPRING_PROFILES_ACTIVE=dev` (human-readable `[%X{correlationId:-none}]` logs); structured single-line Logstash JSON (`logging.structured.format.console=logstash`) is configured in [application-prod.properties](src/main/resources/application-prod.properties) for `prod` deployments.
