"""
Server smm17 GIẢ cho E2E. Chỉ lắng nghe 127.0.0.1. Mô phỏng SMM API v2:
POST /api/v2 (form: key, action) -> JSON; số trả dạng chuỗi như đối tác thật; lỗi {"error": "..."} với HTTP 200.

Điều khiển từ test (chỉ loopback):
  POST /__control  {"services": [...]} | {"services_status": 500} | {"balance": "123"} | {"reset": true}
                   {"add_status": 500 | null} | {"add_error": "msg" | null} | {"statuses": {"<mã>": {...}}}
  GET  /__requests -> {"services": n, "balance": n, ...}
  GET  /__orders   -> [{"order": "...", "link": "...", "service": "...", "quantity": "..."}]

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
# Tin Telegram giả nhận được (không bị xoá khi reset để test kiểm cảnh báo phát sinh từ trước).
_telegram: list = []


def _reset() -> None:
    with _lock:
        # Mã đơn không quay lại số cũ khi reset: DB bắt mã đơn đối tác phải duy nhất.
        next_order = _state.get("next_order", 500000)
        _state.clear()
        _state.update({"currency": "VND", "services": [], "services_status": None, "balance": DEFAULT_BALANCE, "requests": {},
                       "add_status": None, "add_error": None, "statuses": {}, "orders": [], "next_order": next_order,
                       "refill_error": None, "refills": [], "next_refill": 80000, "refill_statuses": {}})


class Handler(BaseHTTPRequestHandler):
    api_key = ""
    telegram_token = ""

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
        if self.path == "/__fx":  # Vietcombank giả
            self._send(200, b'<ExrateList><Exrate CurrencyCode="USD" Buy="25,960.00" Transfer="25,990.00" Sell="26,370.00" /></ExrateList>')
        elif self.path == "/__requests":
            with _lock:
                self._send(200, dict(_state["requests"]))
        elif self.path == "/__orders":
            with _lock:
                self._send(200, list(_state["orders"]))
        elif self.path == "/__refills":
            with _lock:
                self._send(200, list(_state["refills"]))
        elif self.path == "/__telegram":
            with _lock:
                self._send(200, list(_telegram))
        else:
            self._send(404, {"error": "not found"})

    def do_POST(self):
        if self.path == "/__control":
            data = json.loads(self._body() or b"{}")
            if data.get("reset"):
                _reset()
            with _lock:
                for k in ("services", "services_status", "balance", "currency", "add_status", "add_error", "refill_error"):
                    if k in data:
                        _state[k] = data[k]
                if "statuses" in data:
                    _state["statuses"].update(data["statuses"])
            self._send(200, {"ok": True})
            return

        # Telegram giả: POST /bot<token>/sendMessage (JSON). Chỉ nhận đúng token cấu hình.
        if self.path.startswith("/bot") and self.path.endswith("/sendMessage"):
            token = self.path[len("/bot"):-len("/sendMessage")]
            data = json.loads(self._body() or b"{}")
            if token != self.telegram_token:
                self._send(401, {"ok": False, "description": "Unauthorized"})
                return
            with _lock:
                _telegram.append({"chat_id": data.get("chat_id"), "text": data.get("text")})
            self._send(200, {"ok": True, "result": {}})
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
            self._send(200, {"balance": state["balance"], "currency": state.get("currency", "VND")})
        elif action == "add":
            if state["add_status"]:
                self._send(int(state["add_status"]), b"Internal Server Error")
            elif state["add_error"]:
                self._send(200, {"error": state["add_error"]})
            else:
                with _lock:
                    _state["next_order"] += 1
                    oid = _state["next_order"]
                    _state["orders"].append({"order": str(oid), "link": form.get("link"),
                                             "service": form.get("service"), "quantity": form.get("quantity"),
                                             "comments": form.get("comments"), "params": sorted(form.keys())})
                self._send(200, {"order": oid})
        elif action == "refill":
            if state["refill_error"]:
                self._send(200, {"error": state["refill_error"]})
            else:
                with _lock:
                    _state["next_refill"] += 1
                    rid = _state["next_refill"]
                    _state["refills"].append({"refill": str(rid), "order": form.get("order")})
                self._send(200, {"refill": rid})
        elif action == "refill_status":
            ids = (form.get("refills") or form.get("refill") or "").split(",")
            # Mảng, đúng ví dụ trong tài liệu smm17.
            self._send(200, [{"refill": i, "status": state["refill_statuses"].get(i, "Pending")} for i in ids])
        elif action == "status":
            ids = (form.get("orders") or form.get("order") or "").split(",")
            created = {o["order"]: o for o in state["orders"]}
            out = {}
            for i in ids:
                st = state["statuses"].get(i)
                if st:
                    out[i] = st
                elif i in created:  # đơn giả đã tạo, test chưa đặt trạng thái: giống đối tác thật
                    out[i] = {"charge": "0", "start_count": "0", "status": "Pending",
                              "remains": created[i]["quantity"], "currency": "VND"}
                else:
                    out[i] = {"error": "Incorrect order ID"}
            self._send(200, out)
        else:
            self._send(200, {"error": "Incorrect request"})


def main() -> None:
    port, key = int(sys.argv[1]), sys.argv[2]
    Handler.telegram_token = sys.argv[3] if len(sys.argv) > 3 else ""
    _reset()
    Handler.api_key = key
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.serve_forever()


if __name__ == "__main__":
    main()
