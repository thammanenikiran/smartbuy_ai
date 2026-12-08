# SmartBuy AI — Isolated k6 Performance, Stress & Concurrency Test Suite

All scripts run via Docker (`grafana/k6:latest`) against an **isolated** MySQL 8 instance (`smartbuy-perf-mysql` / `smartbuy_perf_db`) and isolated application stack (`docker-compose.perf.yml`) on `127.0.0.1:18080`. Live `smartbuy_db` records and `mysql_data` volumes are never modified.

---

## Scripts Overview

| Script | Purpose |
| :--- | :--- |
| `seed.js` | Idempotently seeds 4 categories, 4 brands, 25+ catalog products (plus `PERF-CONC-STOCK5`), and 50 pooled customer accounts with addresses and seeded orders/shipments inside `smartbuy_perf_db`. |
| `smoke.js` | 1–5 VUs across browsing, search, details, AI recommendations, cart, COD checkout, tracking, and admin endpoints. |
| `load-stages.js` | Parameterized mixed e-commerce workload supporting `STAGE_PROFILE=vu10`, `vu25`, `vu50`, `vu100`, or `gradual` (10 -> 25 -> 50 -> 100 VUs). |
| `stress.js` | Controlled step-up stress test (`25 -> 50 -> 100 -> 150 -> 200` VUs) with fail-safe circuit-breaker thresholds (`p95 < 12000ms`, `failed < 35%`). |
| `spike.js` | Sudden traffic burst (`10 -> 120 -> 10` VUs) testing burst absorption and post-spike recovery. |
| `soak.js` | Extended-duration steady workload (`30` VUs, configurable `SOAK_DURATION`) checking memory stability and connection pool leaks. |
| `concurrency.js` | 20 VUs racing for 5 units of `PERF-CONC-STOCK5`, 10 VUs racing an identical `X-Idempotency-Key`, cross-customer isolation (`403`/`404`), and health recovery. |

---

## Exact PowerShell & Docker Execution Commands

### 1. Start Isolated Performance Stack (No Impact on Live `smartbuy_db`)
```powershell
docker compose -f docker-compose.perf.yml --env-file .env up -d --wait
```

### 2. Seed Isolated Test Fixtures (`smartbuy_perf_db`)
```powershell
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run /scripts/seed.js
```

### 3. Run Individual k6 Stages (All Support Prometheus Telemetry via `scripts/run-perf-suite.ps1`)
```powershell
# Smoke (3 VUs)
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run --summary-export=/results/smoke.json /scripts/smoke.js

# Gradual Load (10 -> 25 -> 50 -> 100 VUs) or single tiers (vu10, vu25, vu50, vu100)
docker compose -f docker-compose.perf.yml --env-file .env run --rm -e STAGE_PROFILE=vu10 k6 run --summary-export=/results/load-vu10.json /scripts/load-stages.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm -e STAGE_PROFILE=vu25 k6 run --summary-export=/results/load-vu25.json /scripts/load-stages.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm -e STAGE_PROFILE=vu50 k6 run --summary-export=/results/load-vu50.json /scripts/load-stages.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm -e STAGE_PROFILE=vu100 k6 run --summary-export=/results/load-vu100.json /scripts/load-stages.js

# Controlled Stress, Spike, Soak, Concurrency
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run --summary-export=/results/stress.json /scripts/stress.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run --summary-export=/results/spike.json /scripts/spike.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run --summary-export=/results/soak.json /scripts/soak.js
docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run --summary-export=/results/concurrency.json /scripts/concurrency.js
```

### 4. Automated Monitored Suite Runner (Correlates k6 + Prometheus + cAdvisor)
```powershell
.\scripts\run-perf-suite.ps1 -Phase baseline
.\scripts\run-perf-suite.ps1 -Phase optimized
```

### 5. Stop & Remove Isolated Perf Containers
```powershell
docker compose -f docker-compose.perf.yml --env-file .env down
```
