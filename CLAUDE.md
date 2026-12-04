# CLAUDE.md — viplikesub

Đọc file này trước tiên. Đây là file mục lục: chi tiết nằm trong `.claude/docs/`. Mở đúng tài liệu trước khi đụng vào mảng đó.

## 1. Tổng quan dự án

viplikesub là website SMM panel tiếng Việt, bán lại dịch vụ tăng tương tác mạng xã hội (like, follow, view, bình luận)
cho khách lẻ, tính bằng VNĐ. Nguồn hàng duy nhất là smm17.net qua SMM API v2. Web chỉ làm: bán, giữ tiền trong ví nội bộ
của khách, gửi đơn sang smm17, theo dõi trạng thái, hoàn tiền đúng, bảo hành (refill) và API bán lại chuẩn SMM v2
(`POST /api/v2`, package `reseller`, mặc định TẮT, chỉ bật sau CP7, chỉ khách được admin cấp quyền). Không có bot, không có đối tác
khác, không có đối tác giả lập, không có hệ thống tự động hoá nào khác.

Trạng thái: đang làm theo từng checkpoint (xem `.claude/docs/workflow.md`). CP1–CP6 đã có code (tài khoản, ví, danh mục,
đặt đơn, đồng bộ, hoàn tiền, Custom Comments, bảo hành, tổng quan, Telegram, cài đặt, bộ deploy). Còn CP7 (chạy thật).

## 2. Công nghệ

- Backend: Java 21, Spring Boot 4.2 (đã chốt thay 3.x vì 3.5 hết hỗ trợ miễn phí), Spring Security 7 + JWT (jjwt),
  Spring Data JPA, Flyway, MySQL 8.4, Maven (wrapper). Jackson 3 (`tools.jackson`).
- Frontend: React 19 + Vite 8 + TypeScript 7 + Tailwind CSS 4 + TanStack Query 5 + React Router 8, lint bằng oxlint.
- Test: JUnit 5 (H2 cho chạy nhanh, MySQL 8 thật qua Testcontainers cho migration), PIT cho kiểm tra đột biến,
  Playwright (Python, pytest) cho E2E, server smm17 giả viết bằng Python chạy trong máy cho E2E.
- Deploy: Docker Compose đúng 4 service: Caddy, frontend, backend, MySQL.
- Cảnh báo: Telegram Bot API (chỉ cho admin).

## 3. Lệnh phát triển

Cấu trúc dự kiến: `backend/`, `frontend/`, `e2e/`, `deploy/`, `scripts/`. Các lệnh dưới đây có hiệu lực từ CP1; nếu lệnh
chưa tồn tại thì tạo đúng như mô tả, không tự nghĩ lệnh khác. Trên Windows dùng `mvnw.cmd`.

```bash
# Backend
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # API ở :8080, smm17 mặc định TẮT
./mvnw test                                            # unit + integration trên H2
./mvnw verify -Pmysql-it                               # cùng bộ test + Flyway trên MySQL thật (cần Docker)
./mvnw -Ppitest test-compile org.pitest:pitest-maven:mutationCoverage   # kiểm tra đột biến cho quy tắc nghiệp vụ
./mvnw package -DskipTests                             # build jar

# Frontend
cd frontend
npm ci
npm run dev          # Vite ở :5173, proxy /api sang :8080
npm run typecheck && npm run lint
npm run build        # xuất ra dist/

# E2E (mỗi lần chạy dựng môi trường sạch)
cd e2e
python -m venv .venv && . .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.txt && playwright install chromium
python -I -m pytest                             # tự build, MySQL tạm + backend + frontend mới, chạy xong tự dọn

# Deploy (chi tiết: deploy/README.md) — đúng 4 service: caddy, frontend, backend, mysql
scripts/check-prod-config.sh deploy/.env        # bắt buộc "ĐẠT" trước mọi lần deploy
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
scripts/backup-db.sh                            # cron 3 giờ sáng trên máy chủ, giữ 14 ngày
scripts/restore-db.sh <file.sql.gz>
bash scripts/test-check-prod-config.sh          # kiểm thử script kiểm tra cấu hình
```

Biến môi trường bắt buộc: xem `.claude/docs/security.md`. Không bao giờ commit giá trị thật; `deploy/.env.example` chỉ chứa giá trị mẫu.

## 4. Tóm tắt logic cốt lõi

- Tiền: giá gói lưu THEO ĐƠN VỊ, kiểu `DECIMAL(18,4)`. Giá khi nhập = `rate × tỷ giá giá vốn / 1000 × (1 + lãi)` làm tròn LÊN 0,01đ
  (lãi mặc định 30%). Không bao giờ làm tròn giá đơn vị lên 1đ. Tiền đơn = giá × số lượng, làm tròn LÊN 0,01đ.
  Chi tiết: `.claude/docs/pricing.md`.
- Đặt đơn: kiểm tra (đối tác đang bật, số dư smm17 trên ngưỡng dừng, dữ liệu hợp lệ) → trừ ví + tạo đơn + tạo bản ghi
  "chờ gửi" trong MỘT transaction, không gọi mạng. Worker (~10 giây) gửi sau khi commit, claim bằng UPDATE có điều kiện
  + lease. Chi tiết: `.claude/docs/order_lifecycle.md`.
- Phân loại kết quả gửi: có mã `order` → ĐÃ GỬI; `{"error"}` rõ ràng → TỪ CHỐI + hoàn toàn bộ; không kết nối được /
  HTTP 429 → gửi lại (tối đa 5 lần) rồi hoàn tiền; timeout đọc / 5xx / JSON hỏng / thiếu mã → KHÔNG RÕ → CẦN KIỂM TRA,
  không bao giờ tự gửi lại.
- Đồng bộ trạng thái theo lô 100 mã, mỗi ~2 phút, ngoài transaction. Canceled → hoàn toàn bộ; Partial → hoàn
  `làm_tròn_xuống(tổng_tiền × remains / số_lượng, 0,01)`. Mỗi đơn chỉ hoàn 1 lần, bảo đảm bằng ràng buộc unique trong DB.
- Danh mục: bản chụp dịch vụ smm17 lưu trong DB, tải lại mỗi 24 giờ + nút tay. Tải lỗi / rỗng → không thay đổi gì.
  Dịch vụ bị gỡ hoặc giá vốn vượt giá bán thấp nhất → tự ngừng bán + Telegram. Chi tiết: `.claude/docs/catalog.md`.

## 5. Ràng buộc bắt buộc

Không bao giờ thay đổi, không bao giờ giả định khác:

1. Không gọi mạng trong transaction có đụng tới ví. Không có ngoại lệ.
2. Không bao giờ tự gửi lại đơn có kết quả KHÔNG RÕ. Đơn trùng = mất tiền thật 2 lần.
3. Không huỷ đơn đã gửi (smm17 không có API huỷ). Không cho ai sửa tay trạng thái của đơn đã gửi.
4. Mỗi đơn chỉ hoàn tiền đúng 1 lần, bảo đảm bằng DB chứ không chỉ bằng code.
5. Không gửi ghi chú của khách sang smm17. `comments` chỉ dùng cho loại `Custom Comments`, lấy từ ô nhập riêng.
   Chỉ bán loại `Default` và `Custom Comments`; `Package`, `Special`, `Special 1` bị khoá.
6. Không bao giờ tự đổi giá bán, không bao giờ tự bật lại sản phẩm đã ngừng bán.
7. API key smm17 chỉ nằm trong biến môi trường (`SMM17_API_KEY`). Không lưu DB, không hiện UI, không ghi log / Telegram /
   thông báo lỗi. Che key trong mọi chuỗi lấy từ phản hồi đối tác. Địa chỉ API cố định trong cấu hình, chỉ https
   (http chỉ cho địa chỉ loopback khi test).
8. smm17 mặc định TẮT. Tắt hoặc thiếu key → đơn bị từ chối trước khi trừ ví, không có lời gọi mạng nào.
9. Không test nào gọi smm17.net thật. Chỉ chạy thật ở CP7, có phê duyệt riêng của người dùng trước mỗi bước tốn tiền.
10. Trang khách không lộ tên đối tác. Lỗi hiện cho khách dùng câu chung ("Dịch vụ đang bảo trì").
11. Đường dẫn API không tồn tại trả 404, không trả 500.
12. Giả định phải ghi rõ trong code + giao diện cho tới khi CP7 xác nhận: `rate` của smm17 là giá USD / 1000 đơn vị,
    quy ra VNĐ theo tỷ giá đã lưu. Còn phải đối chiếu với `charge` của đơn thật.
13. Thao tác xử lý của admin (gắn mã đơn có sẵn, cấp thêm 1 lượt gửi, hoàn tiền) bắt buộc có lý do, xác nhận và ghi lịch sử.
14. Không có tài khoản mẫu ở production. Admin đầu tiên tạo từ biến môi trường, chỉ khi DB chưa có admin.

### Quy tắc git và cách làm việc

- Không bao giờ commit trên `main`. Trước khi làm tính năng hoặc sửa lỗi, tạo nhánh mới: `feature/<mô-tả>` hoặc
  `bug/<mô-tả>` (chữ thường, không dấu, nối bằng gạch ngang, VD `feature/cp1-wallet-topup`, `bug/partial-refund-rounding`).
- Làm theo checkpoint: kế hoạch ngắn → người dùng duyệt → code → tự kiểm tra (test, build, E2E) → báo cáo → người dùng
  duyệt → commit.
- Không push, không merge khi chưa được yêu cầu. Gặp tình huống ngoài kế hoạch → dừng và hỏi, không tự mở rộng phạm vi.
- Trao đổi, báo cáo và tài liệu viết bằng tiếng Việt.
- Dòng cuối commit message: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## 6. Tài liệu chi tiết

| Chủ đề | File | Đọc trước khi |
|---|---|---|
| Kiến trúc, module, package, mô hình dữ liệu | [.claude/docs/architecture.md](.claude/docs/architecture.md) | tạo module, bảng hoặc endpoint |
| API smm17 và quy tắc client | [.claude/docs/smm17_api.md](.claude/docs/smm17_api.md) | đụng vào client đối tác |
| Vòng đời đơn, worker, phân loại, đồng bộ, hoàn tiền | [.claude/docs/order_lifecycle.md](.claude/docs/order_lifecycle.md) | làm bất cứ gì liên quan đơn hàng |
| Giá, tiền, làm tròn, cấp khách | [.claude/docs/pricing.md](.claude/docs/pricing.md) | tính toán giá hoặc tiền |
| Ví, nạp tiền, sổ cái, admin cộng trừ tiền | [.claude/docs/wallet.md](.claude/docs/wallet.md) | code ví hoặc số dư |
| Bản chụp danh mục, nhập dịch vụ, tự ngừng bán, số dư smm17 | [.claude/docs/catalog.md](.claude/docs/catalog.md) | code danh mục hoặc sản phẩm |
| Bảo hành (refill) | [.claude/docs/refill.md](.claude/docs/refill.md) | code bảo hành |
| Bảo mật, biến môi trường, xác thực | [.claude/docs/security.md](.claude/docs/security.md) | cấu hình, xác thực, ghi log |
| Chiến lược test, smm17 giả, kiểm tra đột biến | [.claude/docs/testing.md](.claude/docs/testing.md) | viết hoặc chạy test |
| Quy tắc giao diện (khách + admin) | [.claude/docs/ui.md](.claude/docs/ui.md) | làm frontend |
| Checkpoint, nhánh, báo cáo, câu hỏi còn mở | [.claude/docs/workflow.md](.claude/docs/workflow.md) | bắt đầu một checkpoint |
