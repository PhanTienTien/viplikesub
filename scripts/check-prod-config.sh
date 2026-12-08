#!/usr/bin/env bash
# Kiểm tra file .env production TRƯỚC khi deploy. Thoát mã 1 nếu có lỗi. Không bao giờ in giá trị bí mật.
#   scripts/check-prod-config.sh deploy/.env                # máy chủ thật
#   scripts/check-prod-config.sh --allow-local deploy/.env  # thử trên máy với SITE_DOMAIN=localhost
set -u

ALLOW_LOCAL=0
if [ "${1:-}" = "--allow-local" ]; then
  ALLOW_LOCAL=1
  shift
fi
ENV_FILE="${1:-}"
if [ -z "$ENV_FILE" ] || [ ! -f "$ENV_FILE" ]; then
  echo "Cách dùng: $0 [--allow-local] <đường dẫn file .env>" >&2
  exit 2
fi

errors=0
warnings=0
err() { echo "LỖI: $*"; errors=$((errors + 1)); }
warn() { echo "CẢNH BÁO: $*"; warnings=$((warnings + 1)); }

# Đọc giá trị một biến từ file .env (dòng KEY=VALUE cuối cùng thắng; bỏ dấu nháy bao ngoài và \r).
get() {
  local line
  line=$(grep -E "^[[:space:]]*$1=" "$ENV_FILE" | tail -n 1) || true
  line=${line#*=}
  line=${line%$'\r'}
  line=${line#\"}; line=${line%\"}
  line=${line#\'}; line=${line%\'}
  printf '%s' "$line"
}

has_key() { grep -qE "^[[:space:]]*$1=" "$ENV_FILE"; }

# 1. Biến bắt buộc.
for k in SITE_DOMAIN ACME_EMAIL DB_URL DB_USERNAME DB_PASSWORD MYSQL_ROOT_PASSWORD JWT_SECRET \
         ADMIN_BOOTSTRAP_USERNAME ADMIN_BOOTSTRAP_EMAIL ADMIN_BOOTSTRAP_PASSWORD; do
  if [ -z "$(get "$k")" ]; then err "thiếu $k"; fi
done

# 2. Giá trị mẫu / giá trị dev.
while IFS= read -r line; do
  key=${line%%=*}
  err "$key vẫn là giá trị mẫu CHANGE_ME"
done < <(grep -E '^[A-Z_]+=.*CHANGE_ME' "$ENV_FILE" || true)
for k in DB_PASSWORD MYSQL_ROOT_PASSWORD ADMIN_BOOTSTRAP_PASSWORD JWT_SECRET; do
  v=$(get "$k")
  case "$v" in
    viplikesub_dev|viplikesub_dev_root|admin-dev-password|dev-only-secret*|test-secret*|password*|123456*)
      err "$k đang dùng giá trị dev / quá dễ đoán" ;;
  esac
done

# 3. Độ dài bí mật.
jwt=$(get JWT_SECRET)
if [ -n "$jwt" ] && [ "$(printf '%s' "$jwt" | wc -c)" -lt 32 ]; then err "JWT_SECRET phải dài tối thiểu 32 byte"; fi
for k in DB_PASSWORD MYSQL_ROOT_PASSWORD ADMIN_BOOTSTRAP_PASSWORD; do
  v=$(get "$k")
  if [ -n "$v" ] && [ "${#v}" -lt 16 ]; then err "$k phải dài tối thiểu 16 ký tự"; fi
done
dbp=$(get DB_PASSWORD); rootp=$(get MYSQL_ROOT_PASSWORD); adminp=$(get ADMIN_BOOTSTRAP_PASSWORD)
if [ -n "$dbp" ] && { [ "$dbp" = "$rootp" ] || [ "$dbp" = "$adminp" ]; }; then err "DB_PASSWORD không được trùng mật khẩu khác"; fi
if [ -n "$rootp" ] && [ "$rootp" = "$adminp" ]; then err "MYSQL_ROOT_PASSWORD không được trùng ADMIN_BOOTSTRAP_PASSWORD"; fi
if [ -n "$jwt" ] && { [ "$jwt" = "$dbp" ] || [ "$jwt" = "$rootp" ] || [ "$jwt" = "$adminp" ]; }; then err "JWT_SECRET không được trùng mật khẩu"; fi

# 4. DB trỏ đúng MySQL trong compose.
case "$(get DB_URL)" in
  jdbc:mysql://mysql:3306/*) ;;
  "") ;;
  *) err "DB_URL phải trỏ jdbc:mysql://mysql:3306/... (MySQL trong compose)" ;;
esac

# 5. Đối tác smm17.
smm=$(get SMM17_ENABLED)
if [ "$smm" = "true" ]; then
  if [ -z "$(get SMM17_API_KEY)" ]; then err "SMM17_ENABLED=true nhưng thiếu SMM17_API_KEY"; fi
else
  warn "smm17 đang TẮT (SMM17_ENABLED khác true): khách đặt đơn sẽ thấy \"Dịch vụ đang bảo trì\". Bật ở bước chạy thật (CP7)."
fi

# 6. Telegram: đủ cả hai hoặc không có cái nào.
tt=$(get TELEGRAM_BOT_TOKEN); tc=$(get TELEGRAM_CHAT_ID)
if [ -n "$tt" ] && [ -z "$tc" ]; then err "có TELEGRAM_BOT_TOKEN nhưng thiếu TELEGRAM_CHAT_ID"; fi
if [ -z "$tt" ] && [ -n "$tc" ]; then err "có TELEGRAM_CHAT_ID nhưng thiếu TELEGRAM_BOT_TOKEN"; fi
if [ -z "$tt" ] && [ -z "$tc" ]; then warn "chưa cấu hình Telegram: cảnh báo chỉ xem được trong trang quản trị."; fi

# 7. Không được đổi địa chỉ đối tác / Telegram, không được bật profile dev / test / e2e.
for k in PARTNER_SMM17_BASE_URL PARTNER_SMM17_BASEURL ALERT_TELEGRAM_BASE_URL ALERT_TELEGRAM_BASEURL SPRING_APPLICATION_JSON; do
  if has_key "$k"; then err "không được đặt $k (địa chỉ đối tác / Telegram cố định trong cấu hình)"; fi
done
profiles=$(get SPRING_PROFILES_ACTIVE)
case ",$profiles," in
  *,dev,*|*,test,*|*,e2e,*) err "SPRING_PROFILES_ACTIVE không được chứa dev / test / e2e" ;;
esac

# 8. Tên miền.
domain=$(get SITE_DOMAIN)
if [ -n "$domain" ]; then
  if [ "$domain" = "example.com" ]; then err "SITE_DOMAIN vẫn là example.com"; fi
  if printf '%s' "$domain" | grep -qE '^(localhost|127\.|[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$)'; then
    if [ "$ALLOW_LOCAL" = "1" ]; then warn "SITE_DOMAIN=$domain chỉ dùng để thử trên máy"; else err "SITE_DOMAIN phải là tên miền thật (đang là $domain)"; fi
  fi
fi
if [ "$(get ADMIN_BOOTSTRAP_EMAIL)" = "admin@example.com" ]; then err "ADMIN_BOOTSTRAP_EMAIL vẫn là địa chỉ mẫu"; fi
# ACME_EMAIL: Caddy cần đúng 1 địa chỉ (trống thì Caddy không khởi động); Let's Encrypt gửi cảnh báo chứng chỉ về đây.
acme=$(get ACME_EMAIL)
if [ "$acme" = "admin@example.com" ]; then err "ACME_EMAIL vẫn là địa chỉ mẫu"
elif [ -n "$acme" ] && ! printf '%s' "$acme" | grep -qE '^[^[:space:]@]+@[^[:space:]@]+$'; then err "ACME_EMAIL không phải địa chỉ email hợp lệ"; fi

# 9. File .env không được nằm trong git.
if command -v git >/dev/null 2>&1 && git -C "$(dirname "$ENV_FILE")" ls-files --error-unmatch "$(basename "$ENV_FILE")" >/dev/null 2>&1; then
  err "$ENV_FILE đang được git theo dõi — xoá khỏi git ngay (git rm --cached) và đổi toàn bộ bí mật"
fi

echo "----"
if [ "$errors" -gt 0 ]; then
  echo "KHÔNG ĐẠT: $errors lỗi, $warnings cảnh báo. Không deploy."
  exit 1
fi
echo "ĐẠT: 0 lỗi, $warnings cảnh báo."
exit 0
