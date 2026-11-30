# viplikesub

Website SMM panel tiếng Việt (VNĐ) bán lại dịch vụ của smm17.net. Xem `CLAUDE.md` cho tổng quan và quy tắc.

## Cấu trúc

```
backend/    Spring Boot 4.2, Java 21, MySQL 8, Flyway
frontend/   React + Vite + TypeScript + Tailwind + TanStack Query
e2e/        Playwright (Python)
deploy/     docker-compose.yml (production: caddy, frontend, backend, mysql), Caddyfile, .env.example,
            docker-compose.dev.yml (chỉ MySQL cho dev), README.md (hướng dẫn deploy)
scripts/    check-prod-config.sh, backup-db.sh, restore-db.sh, test-check-prod-config.sh
```

Deploy production: xem [deploy/README.md](deploy/README.md).

## Chạy trên máy dev

Cần: JDK 21+, Node 22+, Docker, Python 3.12+ (cho E2E).

```bash
# 1. MySQL dev
docker compose -f deploy/docker-compose.dev.yml up -d

# 2. Backend (cổng 8080). Profile dev tự tạo admin: admin / admin-dev-password
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev     # Windows: mvnw.cmd

# 3. Frontend (cổng 5173, proxy /api sang 8080)
cd frontend
npm ci
npm run dev
```

Mở http://localhost:5173. Trước khi khách nạp tiền, admin vào **Quản trị → Ngân hàng** để nhập tài khoản nhận tiền.

## Kiểm tra

```bash
cd backend
./mvnw test                     # H2
./mvnw verify -Pmysql-it        # MySQL 8 thật qua Testcontainers (cần Docker)
./mvnw -Ppitest test-compile org.pitest:pitest-maven:mutationCoverage   # báo cáo ở target/pit-reports

cd frontend
npm run typecheck && npm run lint && npm run build

cd e2e
python -m venv .venv && .venv/Scripts/activate    # Linux/macOS: . .venv/bin/activate
pip install -r requirements.txt && playwright install chromium
python -I -m pytest             # tự build, dựng MySQL tạm + backend + frontend, chạy xong tự dọn
```
