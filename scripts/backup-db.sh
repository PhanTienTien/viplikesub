#!/usr/bin/env bash
# Backup MySQL production: dump nhất quán (--single-transaction), nén gzip, giữ 14 ngày.
# Chạy từ thư mục gốc repo trên máy chủ. Cron gợi ý (3 giờ sáng):
#   0 3 * * * cd /opt/viplikesub && scripts/backup-db.sh >> deploy/backups/backup.log 2>&1
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
COMPOSE=(docker compose -f "$ROOT/deploy/docker-compose.yml" --env-file "$ROOT/deploy/.env")
DIR="${BACKUP_DIR:-$ROOT/deploy/backups}"
KEEP_DAYS="${BACKUP_KEEP_DAYS:-14}"
STAMP=$(date +%Y%m%d-%H%M%S)
OUT="$DIR/viplikesub-$STAMP.sql.gz"

mkdir -p "$DIR"
chmod 700 "$DIR"
umask 077
# Lỗi giữa chừng (docker / mysqldump hỏng): không để lại file dở dang.
trap 'rm -f "$OUT.part"' EXIT

# Mật khẩu lấy bên trong container (biến MYSQL_ROOT_PASSWORD), không đi qua dòng lệnh của máy chủ.
"${COMPOSE[@]}" exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces --databases viplikesub' \
  | gzip -9 > "$OUT.part"

# Dump hỏng / rỗng thì không giữ.
if ! gzip -t "$OUT.part" || [ "$(gzip -dc "$OUT.part" | grep -c 'CREATE TABLE')" -lt 5 ]; then
  rm -f "$OUT.part"
  echo "$(date -Is) LỖI: bản dump rỗng hoặc hỏng" >&2
  exit 1
fi
mv "$OUT.part" "$OUT"
echo "$(date -Is) OK: $OUT ($(du -h "$OUT" | cut -f1))"

find "$DIR" -name 'viplikesub-*.sql.gz' -type f -mtime +"$KEEP_DAYS" -print -delete
