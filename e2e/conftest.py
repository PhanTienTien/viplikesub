"""
Dựng môi trường SẠCH cho mỗi lần chạy E2E:
  - MySQL 8.4 tạm thời trong Docker (xoá khi xong),
  - backend jar build mới, admin đầu tiên tạo từ biến môi trường,
  - frontend build mới, phục vụ bằng `vite preview` có proxy /api sang backend.
smm17 là server GIẢ trong máy (fake_smm17/server.py, chỉ loopback). Không có lời gọi nào ra ngoài máy.
"""

from __future__ import annotations

import os
import secrets
import socket
import subprocess
import sys
import time
import json
import urllib.error
import urllib.request
from dataclasses import dataclass
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"
FRONTEND = ROOT / "frontend"
LOGS = Path(__file__).resolve().parent / "logs"
IS_WIN = sys.platform.startswith("win")

ADMIN_USERNAME = "e2eadmin"
ADMIN_PASSWORD = "e2e-admin-password"
PARTNER_KEY = "e2e-partner-key"
TELEGRAM_TOKEN = "777:e2e-telegram-token"
TELEGRAM_CHAT = "-100777"
FAKE_SERVER = Path(__file__).resolve().parent / "fake_smm17" / "server.py"


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def run(cmd: list[str], cwd: Path, env: dict | None = None) -> None:
    subprocess.run(cmd, cwd=cwd, env=env, check=True, shell=False)


def wait_for(check, what: str, timeout: float = 120) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            if check():
                return
        except Exception:
            pass
        time.sleep(1)
    raise RuntimeError(f"Hết thời gian chờ {what}")


def http_up(url: str) -> bool:
    try:
        urllib.request.urlopen(url, timeout=2)
        return True
    except urllib.error.HTTPError:
        return True  # có phản hồi HTTP (401/404...) nghĩa là server đã chạy
    except OSError:
        return False


@dataclass
class Stack:
    base_url: str
    admin_username: str
    admin_password: str
    fake_url: str
    container: str

    def sql(self, statement: str) -> None:
        subprocess.run(["docker", "exec", self.container, "mysql", "-ue2e", "-pe2e", "-h127.0.0.1", "viplikesub",
                        "-e", statement], check=True, capture_output=True)

    def control(self, **data) -> None:
        """Lập trình server smm17 giả: services=[...], services_status=500, balance="...", add_status=500, statuses={...}."""
        req = urllib.request.Request(f"{self.fake_url}/__control", data=json.dumps(data).encode("utf-8"),
                                     headers={"Content-Type": "application/json"}, method="POST")
        urllib.request.urlopen(req, timeout=5).read()

    def telegram_messages(self) -> list[dict]:
        """Các tin Telegram giả đã nhận."""
        return json.loads(urllib.request.urlopen(f"{self.fake_url}/__telegram", timeout=5).read())

    def partner_refills(self) -> list[dict]:
        """Các yêu cầu bảo hành server giả đã nhận."""
        return json.loads(urllib.request.urlopen(f"{self.fake_url}/__refills", timeout=5).read())

    def partner_orders(self) -> list[dict]:
        """Các đơn server giả đã nhận qua action=add."""
        return json.loads(urllib.request.urlopen(f"{self.fake_url}/__orders", timeout=5).read())


@pytest.fixture(scope="session")
def stack():
    LOGS.mkdir(exist_ok=True)
    db_port, api_port, web_port, fake_port = free_port(), free_port(), free_port(), free_port()
    fake_url = f"http://127.0.0.1:{fake_port}"
    container = f"vls-e2e-{secrets.token_hex(4)}"
    procs: list[subprocess.Popen] = []

    # 1. Build mới backend + frontend.
    mvnw = str(BACKEND / ("mvnw.cmd" if IS_WIN else "mvnw"))
    run([mvnw, "-q", "-B", "package", "-DskipTests"], cwd=BACKEND)
    npm = "npm.cmd" if IS_WIN else "npm"
    run([npm, "run", "build"], cwd=FRONTEND)
    jar = next((BACKEND / "target").glob("backend-*.jar"))

    try:
        # 2. MySQL tạm thời.
        run(
            [
                "docker", "run", "-d", "--rm", "--name", container,
                "-e", "MYSQL_DATABASE=viplikesub", "-e", "MYSQL_USER=e2e", "-e", "MYSQL_PASSWORD=e2e",
                "-e", "MYSQL_ROOT_PASSWORD=e2e-root", "-p", f"127.0.0.1:{db_port}:3306", "mysql:8.4",
            ],
            cwd=ROOT,
        )
        wait_for(
            lambda: subprocess.run(
                ["docker", "exec", container, "mysql", "-ue2e", "-pe2e", "-h127.0.0.1", "-e", "select 1", "viplikesub"],
                capture_output=True,
            ).returncode == 0,
            "MySQL",
        )

        # 3. smm17 giả (loopback).
        fake_log = open(LOGS / "fake_smm17.log", "w", encoding="utf-8")
        procs.append(subprocess.Popen([sys.executable, "-I", str(FAKE_SERVER), str(fake_port), PARTNER_KEY, TELEGRAM_TOKEN],
                                      stdout=fake_log, stderr=subprocess.STDOUT))
        wait_for(lambda: http_up(f"{fake_url}/__requests"), "smm17 giả")

        # 4. Backend: profile e2e cho phép trỏ base-url sang server giả loopback.
        env = {
            **os.environ,
            "SERVER_PORT": str(api_port),
            "DB_URL": f"jdbc:mysql://127.0.0.1:{db_port}/viplikesub?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC",
            "DB_USERNAME": "e2e",
            "DB_PASSWORD": "e2e",
            "JWT_SECRET": secrets.token_hex(32),
            "ADMIN_BOOTSTRAP_USERNAME": ADMIN_USERNAME,
            "ADMIN_BOOTSTRAP_EMAIL": "e2eadmin@e2e.local",
            "ADMIN_BOOTSTRAP_PASSWORD": ADMIN_PASSWORD,
            "SMM17_ENABLED": "true",
            "SMM17_API_KEY": PARTNER_KEY,
            "TELEGRAM_BOT_TOKEN": TELEGRAM_TOKEN,
            "TELEGRAM_CHAT_ID": TELEGRAM_CHAT,
        }
        backend_log = open(LOGS / "backend.log", "w", encoding="utf-8")
        procs.append(subprocess.Popen(["java", "-jar", str(jar), "--spring.profiles.active=e2e",
                                       f"--partner.smm17.base-url={fake_url}/api/v2",
                                       f"--partner.fx.base-url={fake_url}/__fx",
                                       "--orders.submit-interval=PT2S", "--orders.sync-interval=PT3S",
                                       f"--alert.telegram.base-url={fake_url}", "--alert.dispatch-interval=PT2S"],
                                      cwd=BACKEND, env=env,
                                      stdout=backend_log, stderr=subprocess.STDOUT))
        wait_for(lambda: http_up(f"http://127.0.0.1:{api_port}/api/me"), "backend")

        # Các kịch bản cũ tính bằng VND; test_currency.py tự chuyển sang USD.
        Stack("", "", "", "", container).sql("update settings set setting_value='VND' where setting_key='partner.currency'")

        # 5. Frontend (vite preview + proxy /api).
        web_env = {**os.environ, "VITE_API_TARGET": f"http://127.0.0.1:{api_port}"}
        web_log = open(LOGS / "frontend.log", "w", encoding="utf-8")
        vite = str(FRONTEND / "node_modules" / "vite" / "bin" / "vite.js")
        procs.append(subprocess.Popen(
            ["node", vite, "preview", "--host", "127.0.0.1", "--port", str(web_port), "--strictPort"],
            cwd=FRONTEND, env=web_env, stdout=web_log, stderr=subprocess.STDOUT))
        wait_for(lambda: http_up(f"http://127.0.0.1:{web_port}/"), "frontend")

        yield Stack(f"http://127.0.0.1:{web_port}", ADMIN_USERNAME, ADMIN_PASSWORD, fake_url, container)
    finally:
        for p in procs:
            p.terminate()
            try:
                p.wait(timeout=20)
            except subprocess.TimeoutExpired:
                p.kill()
        subprocess.run(["docker", "rm", "-f", container], capture_output=True)
