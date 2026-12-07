#!/usr/bin/env bash
# SmartBuy AI MySQL + Persistent Product Image Backup Script (Linux / Bash)
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-7}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
IMAGE_VOLUME="${IMAGES_VOLUME_NAME:-smartbuy_backend_product_images}"
METRICS_FILE="${BACKUP_METRICS_FILE:-./monitoring/metrics/backup.prom}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
EPOCH_NOW="$(date +%s)"
START_EPOCH="${EPOCH_NOW}"

DB_BACKUP_DIR="${BACKUP_DIR}/mysql"
IMG_BACKUP_DIR="${BACKUP_DIR}/images"
LOG_FILE="${BACKUP_DIR}/backup.log"

mkdir -p "${DB_BACKUP_DIR}" "${IMG_BACKUP_DIR}" "$(dirname "${METRICS_FILE}")"
chmod 700 "${BACKUP_DIR}" "${DB_BACKUP_DIR}" "${IMG_BACKUP_DIR}"
umask 077

PREV_SUCCESS_TS="0"
PREV_FAILURES="0"
if [ -f "${METRICS_FILE}" ]; then
  PREV_SUCCESS_TS="$(awk '/^smartbuy_backup_last_success_timestamp_seconds /{print $2}' "${METRICS_FILE}" || echo 0)"
  PREV_FAILURES="$(awk '/^smartbuy_backup_failure_total /{print $2}' "${METRICS_FILE}" || echo 0)"
fi
PREV_SUCCESS_TS="${PREV_SUCCESS_TS:-0}"
PREV_FAILURES="${PREV_FAILURES:-0}"

write_metrics() {
  local status="$1"
  local success_ts="$2"
  local fail_total="$3"
  local dur="$(( $(date +%s) - START_EPOCH ))"
  local tmp_file="${METRICS_FILE}.tmp"
  cat > "${tmp_file}" <<EOF
# HELP smartbuy_backup_last_status Last database backup run outcome (1 = success, 0 = failure)
# TYPE smartbuy_backup_last_status gauge
smartbuy_backup_last_status ${status}
# HELP smartbuy_backup_last_success_timestamp_seconds Unix epoch seconds of last successful backup
# TYPE smartbuy_backup_last_success_timestamp_seconds gauge
smartbuy_backup_last_success_timestamp_seconds ${success_ts}
# HELP smartbuy_backup_failure_total Total database backup failures recorded
# TYPE smartbuy_backup_failure_total counter
smartbuy_backup_failure_total ${fail_total}
# HELP smartbuy_backup_duration_seconds Duration of last backup execution in seconds
# TYPE smartbuy_backup_duration_seconds gauge
smartbuy_backup_duration_seconds ${dur}
EOF
  chmod 644 "${tmp_file}"
  mv -f "${tmp_file}" "${METRICS_FILE}"
}

on_error() {
  local fail_total="$(( PREV_FAILURES + 1 ))"
  write_metrics 0 "${PREV_SUCCESS_TS}" "${fail_total}"
  echo "$(date -Iseconds) [FAILURE] timestamp=${TIMESTAMP} fail_total=${fail_total}" >> "${LOG_FILE}"
  echo "ERROR: SmartBuy backup failed (metrics updated to status=0, failure_total=${fail_total})." >&2
}
trap on_error ERR

SQL_GZ_PATH="${DB_BACKUP_DIR}/smartbuy_db_${TIMESTAMP}.sql.gz"
IMG_TAR_PATH="${IMG_BACKUP_DIR}/smartbuy_images_${TIMESTAMP}.tar.gz"
MANIFEST_PATH="${BACKUP_DIR}/backup_manifest_${TIMESTAMP}.txt"

echo "[1/5] Verifying MySQL container health..."
MYSQL_CID="$(docker compose -f "${COMPOSE_FILE}" ps -q mysql)"
if [ -z "${MYSQL_CID}" ]; then
  echo "ERROR: MySQL container is not running for ${COMPOSE_FILE}." >&2
  exit 1
fi

echo "[2/5] Creating compressed MySQL dump -> ${SQL_GZ_PATH}"
docker compose -f "${COMPOSE_FILE}" exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --events --set-gtid-purged=OFF "$MYSQL_DATABASE" | gzip -c' \
  > "${SQL_GZ_PATH}"

if [ ! -s "${SQL_GZ_PATH}" ]; then
  echo "ERROR: MySQL backup file is empty." >&2
  exit 1
fi

echo "[3/5] Backing up persistent product image volume (${IMAGE_VOLUME}) -> ${IMG_TAR_PATH}"
if docker volume inspect "${IMAGE_VOLUME}" >/dev/null 2>&1; then
  docker run --rm \
    -v "${IMAGE_VOLUME}:/source:ro" \
    -v "$(cd "${IMG_BACKUP_DIR}" && pwd):/backup" \
    alpine:3.21 \
    tar -czf "/backup/smartbuy_images_${TIMESTAMP}.tar.gz" -C /source .
else
  TMP_EMPTY="$(mktemp -d)"
  tar -czf "${IMG_TAR_PATH}" -C "${TMP_EMPTY}" .
  rmdir "${TMP_EMPTY}"
fi

echo "[4/5] Verifying archive integrity & SHA-256 checksums..."
gzip -t "${SQL_GZ_PATH}"
tar -tzf "${IMG_TAR_PATH}" >/dev/null

DB_SHA256="$(sha256sum "${SQL_GZ_PATH}" | awk '{print $1}')"
IMG_SHA256="$(sha256sum "${IMG_TAR_PATH}" | awk '{print $1}')"

cat > "${MANIFEST_PATH}" <<EOF
timestamp=${TIMESTAMP}
db_archive=$(basename "${SQL_GZ_PATH}")
db_sha256=${DB_SHA256}
images_archive=$(basename "${IMG_TAR_PATH}")
images_sha256=${IMG_SHA256}
EOF

chmod 600 "${SQL_GZ_PATH}" "${IMG_TAR_PATH}" "${MANIFEST_PATH}"

echo "[5/5] Pruning backups > ${RETENTION_DAYS}d and updating Prometheus backup metrics..."
PRUNED_COUNT="$(find "${BACKUP_DIR}" -type f ! -name "backup.log" -mtime +"${RETENTION_DAYS}" -print -delete | wc -l)"
write_metrics 1 "${EPOCH_NOW}" "${PREV_FAILURES}"
echo "$(date -Iseconds) [OK] timestamp=${TIMESTAMP} pruned=${PRUNED_COUNT}" >> "${LOG_FILE}"

echo "Backup complete:"
echo "  DB Archive     : ${SQL_GZ_PATH} (${DB_SHA256})"
echo "  Images Archive : ${IMG_TAR_PATH} (${IMG_SHA256})"
echo "  Manifest       : ${MANIFEST_PATH}"
echo "  Metrics File   : ${METRICS_FILE} (status=1)"
echo "  Pruned Expired : ${PRUNED_COUNT} file(s)"
