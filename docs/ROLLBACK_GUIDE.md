# SmartBuy AI — Production Rollback Guide

## 1. Rollback Principles
- Every `main`-branch Docker build publishes immutable commit-tagged images to GHCR (`ghcr.io/<owner>/smartbuy-backend:sha-<short_sha>` and `ghcr.io/<owner>/smartbuy-frontend:sha-<short_sha>`).
- **Never delete `mysql_data`** (`docker compose down -v` MUST NOT be run on staging or production).
- Check Flyway schema compatibility before rolling back: additive migrations (such as `V2__performance_indexes.sql` and `V3__add_email_verified_column.sql`) are backward-compatible with `ddl-auto=validate` only when the older application version does not fail validation on unused columns or indexes; restore from your pre-deploy MySQL backup if a breaking migration occurred.

---

## 2. Option A: Rollback via GitHub Actions Manual Workflow (Recommended)
1. Identify the last known-good commit SHA from GitHub Actions (`docker-build.yml` run history) or GHCR package tags (e.g. `sha-1234abc`).
2. Open **Actions -> SmartBuy AI Manual Deployment Template (`deploy-manual.yml`) -> Run workflow**.
3. Enter:
   - `target_environment`: `staging` or `production`
   - `image_tag`: `sha-<previous_good_sha>` (never `latest`)
   - `confirm_deploy`: `true`
4. Approve the GitHub Environment gate and confirm `http://127.0.0.1/api/v1/health` and `http://127.0.0.1/actuator/health` report healthy.

---

## 3. Option B: Direct Host Rollback Over SSH (`docker-compose.prod.yml`)
1. Connect to the host and inspect currently running containers and cached image tags:
   ```bash
   cd /opt/smartbuy
   docker compose -f docker-compose.prod.yml ps
   docker images | grep smartbuy
   ```
2. Back up MySQL cleanly before switching versions:
   ```bash
   docker compose -f docker-compose.prod.yml exec -T mysql \
     sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction "$MYSQL_DATABASE"' \
     > "/opt/smartbuy/backups/smartbuy_pre_rollback_$(date +%F_%H%M%S).sql"
   ```
3. Point `IMAGE_TAG` in your temporary/runtime `.env` file to the previous immutable tag (`sha-<previous_good_sha>`), pull if needed, and recreate only the stateless `backend` and `frontend` containers without touching `mysql_data`:
   ```bash
   docker compose -f docker-compose.prod.yml pull backend frontend
   docker compose -f docker-compose.prod.yml up -d --no-deps backend frontend
   ```
4. Verify logs and health:
   ```bash
   docker compose -f docker-compose.prod.yml ps
   docker compose -f docker-compose.prod.yml logs --tail=50 backend frontend
   curl -fsS http://127.0.0.1/api/v1/health
   curl -fsS http://127.0.0.1/actuator/health
   ```
