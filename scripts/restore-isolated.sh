#!/usr/bin/env bash
# SmartBuy AI Isolated Database & Image Restoration Verification Script (Linux / Bash)
set -euo pipefail

if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <backup.sql.gz> [images.tar.gz] [target_db=smartbuy_restore_verify]" >&2
  exit 1
fi

BACKUP_FILE="$1"
IMAGES_FILE="${2:-}"
TARGET_DB="${3:-smartbuy_restore_verify}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
KEEP_RESTORED_DB="${KEEP_RESTORED_DB:-false}"

if [ "${TARGET_DB}" = "smartbuy_db" ] || [ "${TARGET_DB}" = "${DB_NAME:-smartbuy_db}" ]; then
  echo "SAFETY ABORT: Refusing to restore into live application database '${TARGET_DB}'." >&2
  exit 1
fi

if ! echo "${TARGET_DB}" | grep -Eq '^[a-zA-Z0-9_]+$'; then
  echo "ERROR: Invalid target database identifier '${TARGET_DB}'." >&2
  exit 1
fi

echo "[1/4] Initializing isolated database '${TARGET_DB}'..."
docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot -e 'DROP DATABASE IF EXISTS \`${TARGET_DB}\`; CREATE DATABASE \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;'"

echo "[2/4] Restoring '${BACKUP_FILE}' into '${TARGET_DB}'..."
gunzip -c "${BACKUP_FILE}" | docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot '${TARGET_DB}'"

echo "[3/4] Verifying Flyway history and row counts in '${TARGET_DB}'..."
docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot '${TARGET_DB}' -e 'SELECT COUNT(*) AS flyway_migrations FROM flyway_schema_history WHERE success=1; SELECT (SELECT COUNT(*) FROM products) AS products, (SELECT COUNT(*) FROM users) AS users, (SELECT COUNT(*) FROM orders) AS orders;'"

if [ -n "${IMAGES_FILE}" ] && [ -f "${IMAGES_FILE}" ]; then
  echo "[4/4] Verifying product image archive '${IMAGES_FILE}'..."
  TMP_IMG_DIR="$(mktemp -d)"
  tar -xzf "${IMAGES_FILE}" -C "${TMP_IMG_DIR}"
  echo "  Extracted $(find "${TMP_IMG_DIR}" -type f | wc -l) image file(s) safely."
  rm -rf "${TMP_IMG_DIR}"
fi

if [ "${KEEP_RESTORED_DB}" != "true" ]; then
  docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
    "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot -e 'DROP DATABASE IF EXISTS \`${TARGET_DB}\`;'"
  echo "Cleaned up isolated database '${TARGET_DB}'."
fi
