# SmartBuy AI — Database & Persistent Media Backup Guide

## 1. What Gets Backed Up
1. **MySQL 8.0 Database (`mysql_data` volume):** Point-in-time consistent logical snapshot (`mysqldump --single-transaction --routines --triggers --events --set-gtid-purged=OFF`) compressed with `gzip` -> `backups/mysql/smartbuy_db_<YYYYMMDD_HHMMSS>.sql.gz`.
2. **Persistent Product Images (`smartbuy_backend_product_images` volume):** Tarball of `/app/uploads/products` (served read-only by Nginx at `/uploads/products`) -> `backups/images/smartbuy_images_<YYYYMMDD_HHMMSS>.tar.gz`.
3. **Integrity Manifest:** `backups/backup_manifest_<YYYYMMDD_HHMMSS>.txt` recording SHA-256 checksums for both archives.

All backup directories and files (`backups/`, `*.sql.gz`) are excluded from Git via `.gitignore` and stored outside temporary container filesystems with restricted host permissions (`chmod 600`/`700` on Linux, restrictive user NTFS ACLs via `icacls` on Windows).

---

## 2. Manual Backup Commands

### Windows PowerShell
```powershell
# Default backup to .\backups with 14-day retention
.\scripts\backup-smartbuy.ps1

# Custom backup location and 30-day retention
.\scripts\backup-smartbuy.ps1 -BackupDir "D:\SmartBuyBackups" -RetentionDays 30
```

### Linux / Cloud VM (Bash)
```bash
chmod +x scripts/backup-smartbuy.sh scripts/restore-isolated.sh
./scripts/backup-smartbuy.sh

# Or override target path / retention / compose file
BACKUP_DIR=/var/backups/smartbuy BACKUP_RETENTION_DAYS=30 COMPOSE_FILE=docker-compose.prod.yml ./scripts/backup-smartbuy.sh
```

---

## 3. Scheduled Automated Backups

### Windows Task Scheduler (Daily at 02:00 AM)
```powershell
$action = New-ScheduledTaskAction -Execute "powershell.exe" `
  -Argument "-NoProfile -ExecutionPolicy Bypass -File C:\Users\kk139\smartbuy_backend\scripts\backup-smartbuy.ps1" `
  -WorkingDirectory "C:\Users\kk139\smartbuy_backend"
$trigger = New-ScheduledTaskTrigger -Daily -At 2:00AM
Register-ScheduledTask -TaskName "SmartBuyAI-DailyBackup" -Action $action -Trigger $trigger -RunLevel Highest
```

### Linux Cron (Daily at 02:00 UTC)
Add to `crontab -e`:
```cron
0 2 * * * cd /opt/smartbuy && BACKUP_DIR=/var/backups/smartbuy BACKUP_RETENTION_DAYS=14 COMPOSE_FILE=docker-compose.prod.yml /opt/smartbuy/scripts/backup-smartbuy.sh >> /var/log/smartbuy-backup.log 2>&1
```

---

## 4. Isolated Backup Verification (Non-Destructive)
Never verify backups against the live `smartbuy_db`. Both scripts include a hard safety guard refusing `smartbuy_db`:

### Windows PowerShell
```powershell
.\scripts\restore-isolated.ps1 `
  -BackupFile .\backups\mysql\smartbuy_db_<TIMESTAMP>.sql.gz `
  -ImagesBackupFile .\backups\images\smartbuy_images_<TIMESTAMP>.tar.gz
```

### Linux Bash
```bash
./scripts/restore-isolated.sh \
  ./backups/mysql/smartbuy_db_<TIMESTAMP>.sql.gz \
  ./backups/images/smartbuy_images_<TIMESTAMP>.tar.gz
```
