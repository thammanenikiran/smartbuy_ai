#!/usr/bin/env bash
# SmartBuy AI Disaster Recovery Restoration Script (Linux / Bash)
# Safely restores to an isolated verification DB by default, and requires explicit interactive
# confirmation ("RESTORE <db>") before touching any existing or protected database.
set -euo pipefail

if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <backup.sql.gz> [images.tar.gz] [target_db=smartbuy_restore_verify]" >&2
  exit 1
fi

BACKUP_FILE="$1"
IMAGES_FILE="${2:-}"
TARGET_DB="${3:-smartbuy_restore_verify}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
IMAGE_VOLUME="${IMAGES_VOLUME_NAME:-smartbuy_backend_product_images}"
ALLOW_EXISTING_OVERWRITE="${ALLOW_EXISTING_OVERWRITE:-false}"
KEEP_RESTORED_DB="${KEEP_RESTORED_DB:-false}"

if ! echo "${TARGET_DB}" | grep -Eq '^[a-zA-Z0-9_]+$'; then
  echo "ERROR: Invalid target database identifier '${TARGET_DB}'." >&2
  exit 1
fi

IS_PROTECTED="false"
if [ "${TARGET_DB}" = "smartbuy_db" ] || [ "${TARGET_DB}" = "${DB_NAME:-smartbuy_db}" ]; then
  IS_PROTECTED="true"
fi

DB_EXISTS="$(docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -N -uroot -e \"SHOW DATABASES LIKE '${TARGET_DB}';\"" | tr -d '\r\n')"

if [ "${IS_PROTECTED}" = "true" ] || [ "${DB_EXISTS}" = "${TARGET_DB}" ]; then
  if [ "${ALLOW_EXISTING_OVERWRITE}" != "true" ]; then
    echo "SAFETY ABORT: '${TARGET_DB}' is protected or already exists. Set ALLOW_EXISTING_OVERWRITE=true and confirm interactively." >&2
    exit 1
  fi
  echo "WARNING: Destructive restore requested for existing database '${TARGET_DB}'."
  read -r -p "Type 'RESTORE ${TARGET_DB}' to confirm: " CONFIRM_INPUT
  if [ "${CONFIRM_INPUT}" != "RESTORE ${TARGET_DB}" ]; then
    echo "Confirmation mismatch. Aborted cleanly." >&2
    exit 1
  fi
fi

echo "[1/5] Verifying gzip integrity of '${BACKUP_FILE}'..."
gzip -t "${BACKUP_FILE}"

echo "[2/5] Preparing database '${TARGET_DB}'..."
docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot -e 'DROP DATABASE IF EXISTS \`${TARGET_DB}\`; CREATE DATABASE \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;'"

echo "[3/5] Restoring SQL archive into '${TARGET_DB}'..."
gunzip -c "${BACKUP_FILE}" | docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot '${TARGET_DB}'"

echo "[4/5] Verifying table count, Flyway history, and record counts..."
docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
  "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot '${TARGET_DB}' -e 'SELECT COUNT(*) AS table_count FROM information_schema.tables WHERE table_schema=\"${TARGET_DB}\"; SELECT COUNT(*) AS flyway_migrations FROM flyway_schema_history WHERE success=1; SELECT (SELECT COUNT(*) FROM products) AS products, (SELECT COUNT(*) FROM users) AS users, (SELECT COUNT(*) FROM orders) AS orders, (SELECT COUNT(*) FROM categories) AS categories;'"

if [ -n "${IMAGES_FILE}" ] && [ -f "${IMAGES_FILE}" ]; then
  echo "[5/5] Verifying/restoring product images..."
  if [ "${IS_PROTECTED}" = "true" ] && [ "${ALLOW_EXISTING_OVERWRITE}" = "true" ]; then
    IMG_DIR="$(cd "$(dirname "${IMAGES_FILE}")" && pwd)"
    IMG_NAME="$(basename "${IMAGES_FILE}")"
    docker run --rm -v "${IMAGE_VOLUME}:/target" -v "${IMG_DIR}:/backup:ro" alpine:3.21 \
      sh -c "rm -rf /target/* && tar -xzf /backup/${IMG_NAME} -C /target"
  else
    TMP_IMG="$(mktemp -d)"
    tar -xzf "${IMAGES_FILE}" -C "${TMP_IMG}"
    echo "  Verified $(find "${TMP_IMG}" -type f | wc -l) image file(s) in isolated folder."
    rm -rf "${TMP_IMG}"
  fi
fi

if [ "${IS_PROTECTED}" != "true" ] && [ "${KEEP_RESTORED_DB}" != "true" ]; then
  docker compose -f "${COMPOSE_FILE}" exec -T mysql sh -c \
    "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" mysql -uroot -e 'DROP DATABASE IF EXISTS \`${TARGET_DB}\`;'"
  echo "Dropped isolated verification database '${TARGET_DB}'."
fi
