# SmartBuy AI — Disaster Recovery Guide

## 1. Recovery Objectives & Safety Rules
- **Never run `docker compose down -v`** in production or staging (`mysql_data` and `product_images` hold persistent state).
- Always take a pre-recovery snapshot (or copy existing `/var/lib/mysql` volume state) before replacing live data.
- Verify every backup first against an isolated verification database (`scripts/restore-isolated.ps1` / `scripts/restore-isolated.sh`) and confirm SHA-256 checksums in `backups/backup_manifest_<TIMESTAMP>.txt`.

---

## 2. Scenario A — Accidental Data Loss / Corrupted Database Restore

### Step 1: Verify Candidate Backup in Isolation
```powershell
# PowerShell
.\scripts\restore-isolated.ps1 -BackupFile .\backups\mysql\smartbuy_db_<TIMESTAMP>.sql.gz -ImagesBackupFile .\backups\images\smartbuy_images_<TIMESTAMP>.tar.gz
```
```bash
# Linux
./scripts/restore-isolated.sh ./backups/mysql/smartbuy_db_<TIMESTAMP>.sql.gz ./backups/images/smartbuy_images_<TIMESTAMP>.tar.gz
```

### Step 2: Quiesce Stateless Backend & Take Emergency Snapshot
```bash
docker compose -f docker-compose.prod.yml stop backend frontend
# Optional safety dump of current state before overwriting
./scripts/backup-smartbuy.sh
```

### Step 3: Restore MySQL & Persistent Product Images
```bash
# Restore MySQL into target DB (production runbook)
gunzip -c ./backups/mysql/smartbuy_db_<TIMESTAMP>.sql.gz | \
  docker compose -f docker-compose.prod.yml exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot "$MYSQL_DATABASE"'

# Restore persistent product images volume
docker run --rm \
  -v "${IMAGES_VOLUME_NAME:-smartbuy_backend_product_images}:/target" \
  -v "$(pwd)/backups/images:/backup:ro" \
  alpine:3.21 \
  sh -c "rm -rf /target/* && tar -xzf /backup/smartbuy_images_<TIMESTAMP>.tar.gz -C /target"
```

### Step 4: Restart Services & Validate Health
```bash
docker compose -f docker-compose.prod.yml up -d backend frontend
curl -fsS http://127.0.0.1/api/v1/health
curl -fsS http://127.0.0.1/actuator/health
```

---

## 3. Scenario B — Single Container Failure or Host Reboot
- All services (`mysql`, `backend`, `frontend`, plus `monitoring` profile containers) specify `restart: unless-stopped` and container `healthcheck` directives.
- `backend` waits on `mysql` (`condition: service_healthy`), and `frontend` waits on `backend` (`condition: service_healthy`, checking `/actuator/health/readiness`).
- To recover an unhealthy backend container manually:
  ```bash
  docker compose restart backend
  docker compose logs --tail=100 backend
  ```

---

## 4. Scenario C — Complete Host Rebuild (New Cloud VM / Server)
1. Provision Docker + Docker Compose on the new host, clone the repository (or copy `docker-compose.prod.yml`), and restore `.env` from your secrets manager.
2. Start MySQL first and wait for healthy status:
   ```bash
   docker compose -f docker-compose.prod.yml up -d mysql
   ```
3. Restore the verified `.sql.gz` dump into `mysql` and `.tar.gz` archive into `product_images` (see Scenario A, Step 3).
4. Bring up the full stack (optionally adding `--profile monitoring`):
   ```bash
   docker compose -f docker-compose.prod.yml up -d
   ```
5. Verify `/api/v1/health`, `/actuator/health`, catalog endpoints, and active user login.
