# SmartBuy AI — Disaster Recovery Guide

## 1. Golden Recovery Rules
- **Never run `docker compose down -v`** on any environment holding real data (`mysql_data`, `product_images`, `prometheus_data`, `grafana_data`).
- **Always validate backups in an isolated database first** before touching the live database.
- Both [restore-smartbuy.ps1](scripts/restore-smartbuy.ps1) and [restore-smartbuy.sh](scripts/restore-smartbuy.sh) block overwriting existing/protected databases (`smartbuy_db`) unless explicit confirmation flags (`-AllowExistingOverwrite` + typing `RESTORE <TargetDatabase>`) are supplied.

---

## 2. Verifying a Backup in an Isolated Database (Non-Destructive)

### Windows PowerShell
```powershell
.\scripts\restore-smartbuy.ps1 `
  -BackupFile .\backups\mysql\smartbuy_db_<TIMESTAMP>.sql.gz `
  -ImagesBackupFile .\backups\images\smartbuy_images_<TIMESTAMP>.tar.gz
```

### Linux Bash
```bash
./scripts/restore-smartbuy.sh \
  ./backups/mysql/smartbuy_db_<TIMESTAMP>.sql.gz \
  ./backups/images/smartbuy_images_<TIMESTAMP>.tar.gz
```

This creates `smartbuy_restore_verify`, validates `gzip` integrity, restores tables, prints `table_count`, `flyway_migrations`, `products`, `users`, `orders`, and `categories` counts, verifies image archive extraction, and drops the temporary verification database cleanly.

---

## 3. Recovery Procedures by Failure Scenario

### Scenario A — Spring Boot Backend Failure
1. Inspect container status and structured logs:
   ```powershell
   docker compose ps
   docker compose logs --tail=100 backend
   ```
2. Restart backend (uses `restart: unless-stopped` + `/actuator/health/readiness` probe):
   ```powershell
   docker compose restart backend
   ```
3. Verify `/api/v1/health` (`RUNNING`) and `/actuator/health` (`UP`). If persistent after bad deployment, roll back image tag per [docs/ROLLBACK_GUIDE.md](docs/ROLLBACK_GUIDE.md).

### Scenario B — MySQL Database Container Failure
1. Inspect MySQL status & logs without deleting `mysql_data`:
   ```powershell
   docker compose ps mysql
   docker compose logs --tail=100 mysql
   ```
2. Restart MySQL and verify dependent backend health recovers automatically (`depends_on: condition: service_healthy`):
   ```powershell
   docker compose restart mysql
   ```

### Scenario C — Docker Host / Container Failure
1. Recreate stateless/service containers while preserving persistent volumes:
   ```powershell
   docker compose --profile monitoring up -d
   ```
2. Verify all healthchecks and Prometheus targets report healthy/up.

### Scenario D — Accidental Data Loss / Full Database Restore
1. **Quiesce traffic** so writes stop during recovery:
   ```powershell
   docker compose stop backend frontend
   ```
2. **Verify the chosen archive in isolation** (Section 2 above).
3. **Execute confirmed live restoration**:
   - Windows PowerShell (will prompt to type `RESTORE smartbuy_db`):
     ```powershell
     .\scripts\restore-smartbuy.ps1 `
       -BackupFile .\backups\mysql\smartbuy_db_<TIMESTAMP>.sql.gz `
       -ImagesBackupFile .\backups\images\smartbuy_images_<TIMESTAMP>.tar.gz `
       -TargetDatabase smartbuy_db `
       -AllowExistingOverwrite
     ```
   - Linux Bash (will prompt to type `RESTORE smartbuy_db`):
     ```bash
     ALLOW_EXISTING_OVERWRITE=true ./scripts/restore-smartbuy.sh \
       ./backups/mysql/smartbuy_db_<TIMESTAMP>.sql.gz \
       ./backups/images/smartbuy_images_<TIMESTAMP>.tar.gz \
       smartbuy_db
     ```
4. **Restart services and verify health & data**:
   ```powershell
   docker compose up -d backend frontend
   Invoke-RestMethod -Uri "http://localhost/api/v1/health"
   ```
