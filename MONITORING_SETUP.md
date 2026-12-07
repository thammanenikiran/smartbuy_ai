# SmartBuy AI — Monitoring, Observability & Logging Guide

## 1. Architecture Overview
- **Spring Boot Actuator & Micrometer:** Exposes public liveness/readiness probes (`/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`) and authenticated Prometheus exposition (`/actuator/prometheus`).
- **Nginx Reverse Proxy Guard ([frontend/nginx.conf](frontend/nginx.conf)):** Proxies `/api/` and `/actuator/health` on port `80` while returning `404` on `/actuator/prometheus`, `/actuator/metrics`, and all other internal Actuator endpoints.
- **Prometheus ([monitoring/prometheus/prometheus.yml](monitoring/prometheus/prometheus.yml)):** Scrapes `smartbuy-backend` every `15s` over the private `smartbuy-net` bridge network using a constant-time validated bearer token (`PROMETHEUS_SCRAPE_TOKEN`) written to `/tmp/prom-scrape-token` (`0600`) at container start.
- **cAdvisor:** Exposes container-level CPU and memory metrics internally on `smartbuy-net` (`expose: ["8080"]`, no public host port).
- **Grafana ([monitoring/grafana/](monitoring/grafana/)):** Automatically provisions the Prometheus datasource and `SmartBuy AI - Observability & SRE Overview` dashboard (`monitoring/grafana/dashboards/smartbuy-overview.json`), backed by persistent `grafana_data` volume storage.

---

## 2. Custom Business & AI Metrics (Zero PII)
| Metric Name | Type | Tags | Purpose |
|---|---|---|---|
| `smartbuy_auth_registration_success_total` | Counter | — | Successful customer registrations |
| `smartbuy_auth_registration_failure_total` | Counter | `reason` | Failed registrations (`duplicate_email`, `duplicate_phone`, `invalid_password_length`, `data_integrity`) |
| `smartbuy_auth_login_success_total` | Counter | — | Successful customer/admin logins |
| `smartbuy_auth_login_failure_total` | Counter | — | Failed logins (bad credentials, inactive account, or rate-limited) |
| `smartbuy_catalog_requests_total` | Counter | `endpoint` | Public product catalogue traffic (`list`, `search`, `detail`, `related`) |
| `smartbuy_recommendations_duration_seconds` | Timer/Histogram | `endpoint` | Recommendation API latency (`personalized`, `similar`, `trending`, `fbt`) |
| `smartbuy_recommendations_served_total` | Counter | `type` | Served recommendation batches by strategy |
| `smartbuy_orders_placed_total` | Counter | — | Successful checkout orders |
| `smartbuy_orders_failed_total` | Counter | `reason` | Checkout failures (`insufficient_stock`, `empty_cart`, `payment_method_disabled`, etc.) |
| `smartbuy_inventory_update_success_total` / `failure_total` | Counter | `reason` | Admin inventory adjustments & failures (`negative_stock`, `product_not_found`) |
| `smartbuy_delivery_status_updates_total` | Counter | `status` | Shipment tracking transitions by `ShipmentStatus` |

---

## 3. Starting & Stopping Monitoring Services
Ensure `.env` defines strong secrets for `PROMETHEUS_SCRAPE_TOKEN` and `GRAFANA_ADMIN_PASSWORD` (>= 12 characters):

```powershell
# Start full application + monitoring profile (Prometheus, cAdvisor, Grafana)
docker compose --profile monitoring up -d --build

# Start core application WITHOUT monitoring (recommended for small/resource-constrained cloud VMs)
docker compose up -d --build

# Stop only monitoring containers while keeping core app & database running
docker compose stop prometheus grafana cadvisor
```

Production Compose (`docker-compose.prod.yml`):
```bash
docker compose -f docker-compose.prod.yml --profile monitoring up -d
```

---

## 4. Accessing Grafana & Prometheus Securely
- **Local Development:**
  - Grafana UI: `http://localhost:3001` (bound to `127.0.0.1:${GRAFANA_PORT:-3001}`)
  - Prometheus UI: `http://localhost:9090` (bound to `127.0.0.1:${PROMETHEUS_PORT:-9090}`)
  - Credentials: `GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD` from `.env` (self sign-up disabled).
- **Production Server (Private Access Only via SSH Tunnel):**
  In `docker-compose.prod.yml`, Prometheus has no host port (`expose: ["9090"]` only) and Grafana binds strictly to `127.0.0.1:3001`. Open an encrypted SSH tunnel instead of exposing monitoring ports publicly:
  ```bash
  ssh -N -L 3001:127.0.0.1:3001 <deploy_user>@<server_host>
  ```
  Then open `http://localhost:3001` locally.

---

## 5. Structured Application Logging & Correlation IDs
- **Correlation IDs:** `RequestCorrelationFilter` validates or generates `X-Correlation-ID`, stores it in SLF4J `MDC` (`correlationId`), returns it in responses, and `GlobalExceptionHandler` / security handlers include it as `traceId`.
- **Log Formats:**
  - `dev`: Human-readable structured console format `[%X{correlationId:-none}]`.
  - `prod`: Single-line structured Logstash JSON (`logging.structured.format.console=logstash`, `root=WARN`, `com.smartbuy=INFO`).
- **Docker Log Rotation:** All Compose services enforce `json-file` driver with `max-size: "10m"` and `max-file: "5"` (max 50 MB per container).
- **Zero-PII Logging Policy:** Logs record numeric entity IDs (`userId`, `productId`, `orderId`, `shipmentId`) and event outcomes only — never passwords, JWTs, refresh tokens, or API keys.
