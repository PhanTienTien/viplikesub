#!/usr/bin/env bash
# Khôi phục MySQL production từ một bản backup .sql.gz. GHI ĐÈ toàn bộ dữ liệu hiện tại.
#   scripts/restore-db.sh deploy/backups/viplikesub-20261201-030000.sql.gz
# Đặt RESTORE_CONFIRM=viplikesub để bỏ qua câu hỏi xác nhận (chỉ dùng khi kiểm thử).
set -euo pipefail

FILE="${1:-}"
if [ -z "$FILE" ] || [ ! -f "$FILE" ]; then
  echo "Cách dùng: $0 <file .sql.gz>" >&2
  exit 2
fi
gzip -t "$FILE"

ROOT=$(cd "$(dirname "$0")/.." && pwd)
COMPOSE=(docker compose -f "$ROOT/deploy/docker-compose.yml" --env-file "$ROOT/deploy/.env")

confirm="${RESTORE_CONFIRM:-}"
if [ -z "$confirm" ]; then
  echo "Khôi phục sẽ GHI ĐÈ toàn bộ dữ liệu hiện tại bằng $FILE."
  read -r -p "Gõ tên cơ sở dữ liệu (viplikesub) để xác nhận: " confirm
fi
if [ "$confirm" != "viplikesub" ]; then
  echo "Huỷ." >&2
  exit 1
fi

# Dừng backend để không có đơn / worker ghi vào giữa lúc khôi phục.
"${COMPOSE[@]}" stop backend
gzip -dc "$FILE" | "${COMPOSE[@]}" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot'
"${COMPOSE[@]}" start backend
echo "Đã khôi phục từ $FILE và khởi động lại backend."
