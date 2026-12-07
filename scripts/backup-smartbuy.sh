#!/usr/bin/env bash
# SmartBuy AI MySQL + Persistent Product Image Backup Script (Linux / Bash)
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
IMAGE_VOLUME="${IMAGES_VOLUME_NAME:-smartbuy_backend_product_images}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"

DB_BACKUP_DIR="${BACKUP_DIR}/mysql"
IMG_BACKUP_DIR="${BACKUP_DIR}/images"
mkdir -p "${DB_BACKUP_DIR}" "${IMG_BACKUP_DIR}"
chmod 700 "${BACKUP_DIR}" "${DB_BACKUP_DIR}" "${IMG_BACKUP_DIR}"

SQL_GZ_PATH="${DB_BACKUP_DIR}/smartbuy_db_${TIMESTAMP}.sql.gz"
IMG_TAR_PATH="${IMG_BACKUP_DIR}/smartbuy_images_${TIMESTAMP}.tar.gz"
MANIFEST_PATH="${BACKUP_DIR}/backup_manifest_${TIMESTAMP}.txt"

umask 077

echo "[1/4] Verifying MySQL container health..."
if [ -z "$(docker compose -f "${COMPOSE_FILE}" ps -q mysql)" ]; then
  echo "ERROR: MySQL container is not running for ${COMPOSE_FILE}." >&2
  exit 1
fi

echo "[2/4] Creating compressed MySQL dump -> ${SQL_GZ_PATH}"
docker compose -f "${COMPOSE_FILE}" exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --events --set-gtid-purged=OFF "$MYSQL_DATABASE" | gzip -c' \
  > "${SQL_GZ_PATH}"

if [ ! -s "${SQL_GZ_PATH}" ]; then
  echo "ERROR: MySQL backup file is empty." >&2
  exit 1
fi

echo "[3/4] Backing up persistent product image volume (${IMAGE_VOLUME}) -> ${IMG_TAR_PATH}"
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

echo "[4/4] Generating SHA-256 manifest, securing permissions, and pruning backups > ${RETENTION_DAYS}d..."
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

PRUNED_COUNT="$(find "${BACKUP_DIR}" -type f -mtime +"${RETENTION_DAYS}" -print -delete | wc -l)"

echo "Backup complete:"
echo "  DB Archive     : ${SQL_GZ_PATH} (${DB_SHA256})"
echo "  Images Archive : ${IMG_TAR_PATH} (${IMG_SHA256})"
echo "  Manifest       : ${MANIFEST_PATH}"
echo "  Pruned Expired : ${PRUNED_COUNT} file(s)"
