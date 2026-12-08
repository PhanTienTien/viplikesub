# Deploy production

Compose gồm đúng 4 service: **caddy** (HTTPS, cổng 80/443) → **frontend** (file tĩnh) và **backend** (Spring Boot) →
**mysql** (chỉ mạng nội bộ, không mở cổng). Mọi lệnh chạy từ thư mục gốc repo.

## 1. Chuẩn bị máy chủ (một lần)

- VPS Linux (Ubuntu / Debian), tối thiểu 2 GB RAM. Cài Docker Engine + plugin Compose.
- Mở cổng 80 và 443 (TCP, và UDP 443 cho HTTP/3). Không mở cổng 3306 / 8080.
- Trỏ bản ghi DNS `A` (và `AAAA` nếu có IPv6) của tên miền về IP máy chủ.
- Lấy mã nguồn: `git clone https://github.com/PhanTienTien/viplikesub.git /opt/viplikesub && cd /opt/viplikesub`

## 2. Cấu hình

```bash
cp deploy/.env.example deploy/.env
chmod 600 deploy/.env
# Sửa deploy/.env: SITE_DOMAIN, ACME_EMAIL (bắt buộc, email thật nhận cảnh báo chứng chỉ), mật khẩu (openssl rand -hex 24), JWT_SECRET (openssl rand -hex 32),
# tài khoản admin đầu tiên, Telegram (nếu dùng). Giữ SMM17_ENABLED=false cho tới bước chạy thật.
scripts/check-prod-config.sh deploy/.env      # BẮT BUỘC "ĐẠT" trước khi deploy
```

## 3. Chạy

```bash
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps          # đúng 4 service
docker compose -f deploy/docker-compose.yml --env-file deploy/.env logs -f backend
```

- Mở `https://<tên miền>`, đăng nhập bằng `ADMIN_BOOTSTRAP_USERNAME` / `ADMIN_BOOTSTRAP_PASSWORD`, **đổi mật khẩu ngay**.
  Admin đầu tiên chỉ được tạo khi DB chưa có admin; đổi biến môi trường sau đó không tạo / sửa gì.
- Trong Quản trị: nhập thông tin Ngân hàng, Cài đặt (tên website, liên hệ, ngưỡng), bấm "Gửi thử Telegram".
- Bật smm17 (CP7): đặt `SMM17_ENABLED=true` + `SMM17_API_KEY`, chạy lại kiểm tra cấu hình, rồi
  `docker compose ... up -d backend`. Vào Đối tác → "Kiểm tra kết nối" → "Tải lại danh mục".

## 4. Backup hằng ngày (cron trên máy chủ)

```bash
crontab -e
# Thêm dòng (3 giờ sáng, giữ 14 ngày):
0 3 * * * cd /opt/viplikesub && scripts/backup-db.sh >> deploy/backups/backup.log 2>&1
```

- File: `deploy/backups/viplikesub-YYYYMMDD-HHMMSS.sql.gz` (quyền 600, không vào git).
- **Chép bản backup ra ngoài máy chủ** (máy khác / lưu trữ đám mây), ví dụ thêm vào cron sau backup:
  `rsync -a deploy/backups/ backup-user@may-khac:/backups/viplikesub/`. Backup chỉ nằm trên cùng máy thì mất máy là mất hết.
- Thử khôi phục định kỳ trên máy thử để chắc backup dùng được.

## 5. Khôi phục

```bash
scripts/restore-db.sh deploy/backups/viplikesub-20261201-030000.sql.gz   # hỏi gõ "viplikesub" để xác nhận
```

Script dừng backend, ghi đè DB, rồi khởi động lại backend.

## 6. Cập nhật phiên bản

```bash
scripts/backup-db.sh                                   # backup trước khi cập nhật
git pull
scripts/check-prod-config.sh deploy/.env
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
```

Migration Flyway chạy tự động khi backend khởi động. Đơn đang chờ gửi vẫn nằm trong DB và được worker xử lý tiếp.

## 7. Thử trên máy cá nhân

Đặt `SITE_DOMAIN=localhost` trong một file `.env` thử (vẫn phải có `ACME_EMAIL`, địa chỉ dạng email bất kỳ), chạy `scripts/check-prod-config.sh --allow-local <file>`, rồi
`docker compose ... up -d --build`. Caddy dùng chứng chỉ nội bộ nên trình duyệt sẽ cảnh báo — chỉ dùng để thử.
