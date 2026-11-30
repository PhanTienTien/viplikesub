"""
Server smm17 GIẢ cho E2E. Chỉ lắng nghe 127.0.0.1. Mô phỏng SMM API v2:
POST /api/v2 (form: key, action) -> JSON; số trả dạng chuỗi như đối tác thật; lỗi {"error": "..."} với HTTP 200.

Điều khiển từ test (chỉ loopback):
  POST /__control  {"services": [...]} | {"services_status": 500} | {"balance": "123"} | {"reset": true}
  GET  /__requests -> {"services": n, "balance": n}

Cách chạy: python -I server.py <port> <api_key>
"""

from __future__ import annotations

import json
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

DEFAULT_BALANCE = "2500000.00"

_lock = threading.Lock()
_state: dict = {}


def _reset() -> None:
    with _lock:
        _state.clear()
        _state.update({"services": [], "services_status": None, "balance": DEFAULT_BALANCE, "requests": {}})


class Handler(BaseHTTPRequestHandler):
    api_key = ""

    def log_message(self, fmt, *args):  # im lặng
        pass

    def _send(self, status: int, payload) -> None:
        body = payload if isinstance(payload, bytes) else json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _body(self) -> bytes:
        length = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(length) if length else b""

    def do_GET(self):
        if self.path == "/__requests":
            with _lock:
                self._send(200, dict(_state["requests"]))
        else:
            self._send(404, {"error": "not found"})

    def do_POST(self):
        if self.path == "/__control":
            data = json.loads(self._body() or b"{}")
            if data.get("reset"):
                _reset()
            with _lock:
                for k in ("services", "services_status", "balance"):
                    if k in data:
                        _state[k] = data[k]
            self._send(200, {"ok": True})
            return

        if self.path != "/api/v2":
            self._send(404, {"error": "not found"})
            return

        form = {k: v[0] for k, v in parse_qs(self._body().decode("utf-8")).items()}
        action = form.get("action", "")
        with _lock:
            _state["requests"][action] = _state["requests"].get(action, 0) + 1
            state = dict(_state)

        if form.get("key") != self.api_key:
            self._send(200, {"error": "Invalid API key"})
        elif action == "services":
            if state["services_status"]:
                self._send(int(state["services_status"]), b"Internal Server Error")
            else:
                self._send(200, state["services"])
        elif action == "balance":
            self._send(200, {"balance": state["balance"], "currency": "VND"})
        else:
            self._send(200, {"error": "Incorrect request"})


def main() -> None:
    port, key = int(sys.argv[1]), sys.argv[2]
    _reset()
    Handler.api_key = key
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.serve_forever()


if __name__ == "__main__":
    main()
