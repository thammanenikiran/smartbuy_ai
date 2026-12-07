# SmartBuy AI — Alerting, Notification, Backup & Disaster Recovery Test Report

## 1. Executive Summary
Executed live verification for Grafana automated alerting, severity-based SMTP email delivery & recovery notifications, automated MySQL + product image backups (with 7-day retention & Prometheus metric tracking), backup failure detection, isolated disaster recovery restoration, and full backend + frontend automated regression suites. Zero existing business records in `smartbuy_db` were altered (`products = 7`, `users = 3`, `orders = 1`).

---

## 2. Automated Application & Configuration Verification
| Verification Check | Observed Result |
|---|---|
| Backend Full Build & Test (`mvn -B clean verify`) | **74 tests run, 0 failures, 0 errors, 0 skipped** (`29.607 s`), including [ObservabilityIntegrationTest.java](src/test/java/com/smartbuy/integration/ObservabilityIntegrationTest.java) verifying `smartbuy_db_connectivity_up{application="smartbuy-backend"} 1.0` and `/actuator/prometheus` RBAC/token enforcement |
| Playwright Chromium E2E (`npx playwright test --reporter=list`) | **7 passed (`1.8m`)** across specs `01`–`05` |
| Alerting YAML & Prometheus Config (`mikefarah/yq:4`) | `ALERT_YAML_EXIT=0` across `alert-rules.yml`, `contact-points.yml`, `notification-policies.yml`, `message-templates.yml`, `prometheus.yml` |
| Dashboard JSON (`smartbuy-overview.json`) | Valid JSON (`27` elements / `22` panels across `5` rows including active alerts, backup status/timestamp/failures, target availability, and disk utilization) |
| Monitoring Compose Config (`docker compose --profile monitoring config --quiet`) | `COMPOSE_CONFIG_EXIT=0` |

---

## 3. Prometheus Scrape Targets & Baseline Alert Evaluation
All `5` targets reported `health = up` on `http://localhost:9090/api/v1/targets`:
- `smartbuy-backend` (`up = 1`, `smartbuy_db_connectivity_up = 1`)
- `backup-metrics` (`up = 1`, `smartbuy_backup_last_status = 1`, `smartbuy_backup_failure_total = 1` reflecting controlled failure test below)
- `cadvisor` (`up = 1`, container memory working-set / limit expression = `17.62%`)
- `grafana` (`up = 1`)
- `prometheus` (`up = 1`)

Baseline `grafana_alerting_alerts` counts before outage tests: `normal = 11`, `alerting = 0`, `pending = 0`, `nodata = 0`, `error = 0` (`grafana_alerting_rule_evaluation_failures_total = 0`).

---

## 4. Controlled Alerting, Recovery & SMTP Notification Tests
A temporary internal Python SMTP capture sink container (`smartbuy-smtp-test` on `smartbuy_backend_smartbuy-net:1025`) was connected to Grafana (`GF_SMTP_ENABLED=true`) exclusively for this controlled test, then torn down afterward:

1. **Backend Unavailable Alert (`docker compose stop backend`):**
   - `grafana_alerting_alerts{state="alerting"}` increased from `0` to `1` (`Backend Service Unavailable`).
   - Fail-closed `noDataState: Alerting` also caught missing metrics for `MySQL Database Connectivity Failure`, `Database Connection Pool Exhaustion`, and `High HTTP 5xx Error Rate`.
   - SMTP capture sink logged incoming `[CRITICAL][FIRING]` alert emails addressed to `sre-test@smartbuy.local`.
2. **Backend Recovery & Resolution Notification (`docker compose start backend`):**
   - `smartbuy-backend` returned to `healthy`, and `grafana_alerting_alerts{state="alerting"}` dropped back to `0`.
   - SMTP capture sink logged `[CRITICAL][RESOLVED]` recovery emails for all resolved alerts.
3. **Backup Failure Detection & Recovery:**
   - Executing `.\scripts\backup-smartbuy.ps1 -ComposeFile "docker-compose.nonexistent.yml"` failed safely without modifying containers/DB, updated `smartbuy_backup_last_status` to `0`, incremented `smartbuy_backup_failure_total` to `1`, and drove `grafana_alerting_alerts{state="alerting"}` to `1`.
   - Running `.\scripts\backup-smartbuy.ps1` succeeded (`smartbuy_backup_last_status = 1`), and `grafana_alerting_alerts{state="alerting"}` returned to `0`.
4. **High Resource Usage / Threshold Alert Evaluation:**
   - Every resource/API threshold rule (`sb-high-cpu`, `sb-high-jvm-mem`, `sb-high-container-mem`, `sb-high-latency`, `sb-low-disk`, `sb-hikari-exhaustion`, `sb-http-5xx`, `sb-monitoring-target-down`) was verified against live Prometheus queries and Grafana evaluator metrics (`grafana_alerting_rule_evaluation_failures_total = 0`; `normal = 11`). Synthetic CPU/disk saturation thrashing was intentionally avoided on the host laptop.

---

## 5. Automated Backup, Schedule Dry-Run & Isolated Disaster Recovery
1. **Manual Backup (`.\scripts\backup-smartbuy.ps1`):**
   - Created compressed MySQL dump (`backups/mysql/smartbuy_db_20261207_234605.sql.gz`), product images archive (`backups/images/smartbuy_images_20261207_234605.tar.gz`), and SHA-256 manifest (`backups/backup_manifest_20261207_234605.txt`) with `gzip` + `tar` verification, restricted ACLs, `7`-day retention check (`0` expired files pruned), and Prometheus metrics update (`status = 1`).
2. **Scheduled 02:00 AM IST Check (`.\scripts\install-backup-schedule.ps1 -DryRun`):**
   - Verified daily trigger calculation (`SmartBuyAI-DailyBackup-0200IST`, `02:00` local IST, `-RetentionDays 7`).
3. **Protected Live DB Safety Guard (`.\scripts\restore-smartbuy.ps1 -TargetDatabase "smartbuy_db"`):**
   - Aborted safely (`SAFETY ABORT: Target database 'smartbuy_db' is protected or already exists...`).
4. **Isolated Restoration Verification (`.\scripts\restore-smartbuy.ps1`):**
   - Verified `gzip` integrity, restored into `smartbuy_restore_verify`, confirmed `table_count = 35`, `flyway_migrations = 3`, `products = 7`, `users = 3`, `orders = 1`, `categories = 13`, verified image archive extraction (`0` uploaded files currently present), and dropped `smartbuy_restore_verify`.
5. **Final Live `smartbuy_db` Record Check:** `products = 7`, `users = 3`, `orders = 1` (completely unchanged).

---

## 6. Actions Requiring User Credentials / Manual Configuration
1. **Gmail SMTP / Production Email Credentials:** Update `GF_SMTP_ENABLED=true`, `GF_SMTP_HOST`, `GF_SMTP_USER`, `GF_SMTP_PASSWORD` (16-character Google App Password), and `ALERT_EMAIL_RECIPIENTS` in `.env` per [NOTIFICATION_CONFIGURATION.md](NOTIFICATION_CONFIGURATION.md).
2. **Optional Telegram Integration:** Add `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` to `.env` and copy [contact-points-telegram.yml.example](monitoring/grafana/templates/contact-points-telegram.yml.example) into `monitoring/grafana/provisioning/alerting/` if Telegram delivery is desired.
3. **Register Daily 2:00 AM IST Backup Job:** Run `.\scripts\install-backup-schedule.ps1` on Windows (or add the Linux cron entry from [DATABASE_BACKUP_GUIDE.md](DATABASE_BACKUP_GUIDE.md) on your cloud server) when ready to enable recurring scheduled runs.
