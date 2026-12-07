# SmartBuy AI — Automated Database & Persistent Media Backup Guide

## 1. Backup Scope & Security Guarantees
1. **MySQL 8.0 Database (`mysql_data` volume):** Point-in-time consistent logical snapshot (`mysqldump --single-transaction --routines --triggers --events --set-gtid-purged=OFF`) compressed via `gzip` -> `backups/mysql/smartbuy_db_<YYYYMMDD_HHMMSS>.sql.gz`.
2. **Persistent Product Images (`smartbuy_backend_product_images` volume):** Tarball of `/app/uploads/products` -> `backups/images/smartbuy_images_<YYYYMMDD_HHMMSS>.tar.gz`.
3. **Integrity & Verification:** Every run executes `gzip` decompression verification and `tar -tzf` archive verification before generating SHA-256 checksums (`backups/backup_manifest_<YYYYMMDD_HHMMSS>.txt`).
4. **Retention & Permissions:** Configurable retention (`BACKUP_RETENTION_DAYS=7` default) prunes expired archives automatically. Backups reside outside container filesystems in `backups/` (gitignored), with restricted user-only NTFS ACLs (`icacls` on Windows) or `chmod 600`/`700` on Linux.
5. **Failure Monitoring:** Updates Prometheus metrics in [backup.prom](monitoring/metrics/backup.prom) (`smartbuy_backup_last_status`, `smartbuy_backup_last_success_timestamp_seconds`, `smartbuy_backup_failure_total`, `smartbuy_backup_duration_seconds`) and writes masked non-secret status lines to `backups/backup.log`.

---

## 2. Creating Backups Manually & Checking Status

### Windows PowerShell
```powershell
# Run manual backup (7-day retention default)
.\scripts\backup-smartbuy.ps1

# Custom directory and retention
.\scripts\backup-smartbuy.ps1 -BackupDir "D:\SmartBuyBackups" -RetentionDays 7

# Check backup log, latest manifest, and Prometheus backup metrics
Get-Content .\backups\backup.log -Tail 10
Get-Content .\monitoring\metrics\backup.prom
Invoke-RestMethod -Uri "http://localhost:9090/api/v1/query?query=smartbuy_backup_last_status"
```

### Linux / Cloud VM (Bash)
```bash
chmod +x scripts/backup-smartbuy.sh scripts/restore-smartbuy.sh scripts/restore-isolated.sh
./scripts/backup-smartbuy.sh

# Inspect metrics and logs
tail -n 10 backups/backup.log
cat monitoring/metrics/backup.prom
```

---

## 3. Automated Daily Backup at 2:00 AM IST

### Windows Task Scheduler
```powershell
# Preview schedule calculation
.\scripts\install-backup-schedule.ps1 -DryRun

# Register daily 02:00 AM IST Task Scheduler job
.\scripts\install-backup-schedule.ps1
```

### Linux Cron (2:00 AM IST = `20:30` UTC previous day if server runs UTC)
```cron
# On a UTC host (20:30 UTC == 02:00 AM IST):
30 20 * * * cd /opt/smartbuy && BACKUP_DIR=/var/backups/smartbuy BACKUP_RETENTION_DAYS=7 COMPOSE_FILE=docker-compose.prod.yml /opt/smartbuy/scripts/backup-smartbuy.sh >> /var/log/smartbuy-backup.log 2>&1

# Or on a host with TZ=Asia/Kolkata:
0 2 * * * cd /opt/smartbuy && BACKUP_DIR=/var/backups/smartbuy BACKUP_RETENTION_DAYS=7 COMPOSE_FILE=docker-compose.prod.yml /opt/smartbuy/scripts/backup-smartbuy.sh >> /var/log/smartbuy-backup.log 2>&1
```
