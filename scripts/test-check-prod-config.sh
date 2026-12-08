#!/usr/bin/env bash
# Kiểm thử scripts/check-prod-config.sh: 1 cấu hình đúng phải ĐẠT, mỗi lỗi phải bị CHẶN, không bao giờ in bí mật.
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
CHECK="$HERE/check-prod-config.sh"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
fail=0

DBP="Db-$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"
ROOTP="Root-$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"
ADMP="Adm-$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"
JWT="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')"
TOKEN="999:TOKEN-$(head -c 8 /dev/urandom | od -An -tx1 | tr -d ' \n')"
APIKEY="KEY-$(head -c 8 /dev/urandom | od -An -tx1 | tr -d ' \n')"

good() {
  cat <<EOF
SITE_DOMAIN=shop.likenhanh.vn
ACME_EMAIL=ops@likenhanh.vn
DB_URL=jdbc:mysql://mysql:3306/viplikesub?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
DB_USERNAME=viplikesub
DB_PASSWORD=$DBP
MYSQL_ROOT_PASSWORD=$ROOTP
JWT_SECRET=$JWT
ADMIN_BOOTSTRAP_USERNAME=boss
ADMIN_BOOTSTRAP_EMAIL=boss@likenhanh.vn
ADMIN_BOOTSTRAP_PASSWORD=$ADMP
SMM17_ENABLED=true
SMM17_API_KEY=$APIKEY
TELEGRAM_BOT_TOKEN=$TOKEN
TELEGRAM_CHAT_ID=-100123
EOF
}

# expect <tên> <mã thoát mong đợi> <chuỗi phải có trong output> [tham số thêm...] < nội dung env
expect() {
  local name=$1 code=$2 needle=$3
  shift 3
  local f="$TMP/$name.env"
  cat > "$f"
  local out
  out=$("$CHECK" "$@" "$f" 2>&1)
  local got=$?
  if [ "$got" != "$code" ]; then
    echo "FAIL [$name]: mã thoát $got, mong đợi $code"; echo "$out" | sed 's/^/    /'; fail=1
  elif ! printf '%s' "$out" | grep -qF -- "$needle"; then
    echo "FAIL [$name]: thiếu \"$needle\""; echo "$out" | sed 's/^/    /'; fail=1
  else
    echo "ok   [$name]"
  fi
  for secret in "$DBP" "$ROOTP" "$ADMP" "$JWT" "$TOKEN" "$APIKEY"; do
    if printf '%s' "$out" | grep -qF -- "$secret"; then echo "FAIL [$name]: output lộ bí mật"; fail=1; fi
  done
}

good | expect good 0 "ĐẠT"
good | sed '/^JWT_SECRET=/d' | expect missing_jwt 1 "thiếu JWT_SECRET"
good | sed 's/^DB_PASSWORD=.*/DB_PASSWORD=CHANGE_ME_strong_db_password/' | expect sample 1 "giá trị mẫu"
good | sed 's/^DB_PASSWORD=.*/DB_PASSWORD=viplikesub_dev/' | expect dev_pw 1 "giá trị dev"
good | sed 's/^JWT_SECRET=.*/JWT_SECRET=short-secret/' | expect short_jwt 1 "32 byte"
good | sed 's/^ADMIN_BOOTSTRAP_PASSWORD=.*/ADMIN_BOOTSTRAP_PASSWORD=Short123/' | expect short_admin 1 "16 ký tự"
good | sed "s/^MYSQL_ROOT_PASSWORD=.*/MYSQL_ROOT_PASSWORD=$DBP/" | expect same_pw 1 "không được trùng"
good | sed 's/^SMM17_API_KEY=.*/SMM17_API_KEY=/' | expect smm_no_key 1 "thiếu SMM17_API_KEY"
good | sed 's/^SMM17_ENABLED=.*/SMM17_ENABLED=false/' | expect smm_off 0 "smm17 đang TẮT"
good | sed '/^TELEGRAM_CHAT_ID=/d' | expect telegram_half 1 "thiếu TELEGRAM_CHAT_ID"
{ good; echo "PARTNER_SMM17_BASE_URL=https://evil.example/api/v2"; } | expect base_url 1 "PARTNER_SMM17_BASE_URL"
{ good; echo "SPRING_PROFILES_ACTIVE=prod,dev"; } | expect profile 1 "dev / test / e2e"
good | sed 's#^DB_URL=.*#DB_URL=jdbc:mysql://10.0.0.5:3306/x#' | expect db_url 1 "DB_URL"
good | sed 's/^SITE_DOMAIN=.*/SITE_DOMAIN=localhost/' | expect localhost 1 "tên miền thật"
good | sed 's/^SITE_DOMAIN=.*/SITE_DOMAIN=localhost/' | expect localhost_allowed 0 "chỉ dùng để thử" --allow-local
good | sed 's/^SITE_DOMAIN=.*/SITE_DOMAIN=example.com/' | expect example 1 "example.com"
good | sed 's/^ACME_EMAIL=.*/ACME_EMAIL=/' | expect acme_empty 1 "thiếu ACME_EMAIL"
good | sed '/^ACME_EMAIL=/d' | expect acme_missing 1 "thiếu ACME_EMAIL"
good | sed '/^ACME_EMAIL=/d; s/^SITE_DOMAIN=.*/SITE_DOMAIN=localhost/' | expect acme_missing_local 1 "thiếu ACME_EMAIL" --allow-local
good | sed 's/^ACME_EMAIL=.*/ACME_EMAIL=admin@example.com/' | expect acme_sample 1 "ACME_EMAIL vẫn là địa chỉ mẫu"
good | sed 's/^ACME_EMAIL=.*/ACME_EMAIL=ops likenhanh.vn/' | expect acme_invalid 1 "ACME_EMAIL không phải địa chỉ email"
good | sed 's/$/\r/' | expect crlf 0 "ĐẠT"

if [ "$fail" -ne 0 ]; then echo "CÓ TEST HỎNG"; exit 1; fi
echo "Tất cả test check-prod-config đều qua."
