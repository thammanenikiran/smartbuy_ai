# SmartBuy AI — Automated Grafana & Prometheus Alerting Setup

## 1. Provisioned Alert Architecture
Alerting is declaratively provisioned via [alert-rules.yml](monitoring/grafana/provisioning/alerting/alert-rules.yml) under Grafana Unified Alerting (`GF_UNIFIED_ALERTING_ENABLED=true`).

All rules enforce fail-closed monitoring:
- `noDataState: Alerting` and `execErrState: Alerting` on every rule so missing metrics or Prometheus scrape gaps are **never** treated as healthy.
- `severity` labels (`critical` or `warning`) route notifications cleanly through [notification-policies.yml](monitoring/grafana/provisioning/alerting/notification-policies.yml).
- Recovery notifications (`RESOLVED`) are enabled on all contact points (`disableResolveMessage: false`).

---

## 2. Configured Alert Rules

### Critical Availability & Error Rules (`smartbuy_critical_availability`, 30s evaluation)
| UID | Alert Rule | Metric / PromQL Condition | Pending (`for`) |
|---|---|---|---|
| `sb-backend-down` | Backend Service Unavailable | `up{job="smartbuy-backend"} < 1` | `30s` |
| `sb-mysql-down` | MySQL Database Connectivity Failure | `smartbuy_db_connectivity_up{job="smartbuy-backend"} < 1` | `30s` |
| `sb-hikari-exhaustion` | Database Connection Pool Exhaustion | `(hikaricp_connections_active / clamp_min(hikaricp_connections_max, 1)) * 100 > 85` | `1m` |
| `sb-backup-failed` | Database Backup Failure | `min(smartbuy_backup_last_status) < 1` | `30s` |
| `sb-http-5xx` | High HTTP 5xx Error Rate | `5xx % > 5%` when `rate(http_server_requests_seconds_count[5m]) >= 0.05` (with `up == 1` idle gate) | `1m` |

### Performance & Infrastructure Rules (`smartbuy_performance_and_infra`, 1m evaluation)
| UID | Alert Rule | Metric / PromQL Condition | Pending (`for`) |
|---|---|---|---|
| `sb-high-cpu` | High Backend CPU Utilization | `process_cpu_usage{job="smartbuy-backend"} * 100 > 85` | `2m` |
| `sb-high-jvm-mem` | High JVM Heap Memory Utilization | `100 * (heap_used / clamp_min(heap_max, 1)) > 85` | `2m` |
| `sb-high-container-mem` | High Container Memory Utilization | Container working-set / memory limit `> 85%` | `2m` |
| `sb-high-latency` | High API Response Latency (p95) | `histogram_quantile(0.95, ...) > 1.5` seconds (with `up == 1` idle gate) | `2m` |
| `sb-low-disk` | Low Host Disk Space | `100 * (1 - disk_free_bytes / disk_total_bytes) > 85` | `2m` |
| `sb-monitoring-target-down` | Monitoring Target Unavailable | `min(up{job=~"smartbuy-backend|cadvisor|prometheus|backup-metrics|grafana"}) < 1` | `1m` |

---

## 3. Useful Verification & Alert Testing Commands

### Inspect Prometheus Targets & Alerting Metrics
```powershell
# Check Prometheus scrape targets
(Invoke-RestMethod -Uri "http://localhost:9090/api/v1/targets").data.activeTargets |
  Select-Object @{n='job';e={$_.labels.job}}, health, lastError

# Query active firing alerts in Grafana via Prometheus
Invoke-RestMethod -Uri "http://localhost:9090/api/v1/query?query=grafana_alerting_active_alerts"
```

### Controlled Local Alert Tests
1. **Trigger & Recover Backend Unavailable Alert:**
   ```powershell
   docker compose stop backend
   # Wait ~65s for Prometheus scrape + 30s evaluation + 30s pending window
   Invoke-RestMethod -Uri "http://localhost:9090/api/v1/query?query=grafana_alerting_active_alerts"

   # Recover backend and verify alert returns to 0 (and sends RESOLVED notification)
   docker compose start backend
   ```
2. **Trigger & Recover Backup Failure Alert:**
   ```powershell
   # Safe non-destructive failure simulation (targets nonexistent compose file)
   .\scripts\backup-smartbuy.ps1 -ComposeFile docker-compose.nonexistent.yml
   # Restore healthy backup status
   .\scripts\backup-smartbuy.ps1
   ```
