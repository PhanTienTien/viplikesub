"""CSP của Caddy (deploy/Caddyfile) — E2E không chạy qua Caddy nên kiểm tra tĩnh ở đây.

Ảnh QR nạp tiền cần đăng nhập nên trang tải bằng fetch rồi hiện qua URL `blob:`. Thiếu `blob:` trong img-src thì
trình duyệt chặn ảnh ở production (trang Ví và xem trước ở admin) dù mọi test khác vẫn đạt.
"""

import re
from pathlib import Path

CADDYFILE = Path(__file__).resolve().parent.parent / "deploy" / "Caddyfile"


def csp_directives() -> dict[str, list[str]]:
    m = re.search(r'Content-Security-Policy\s+"([^"]+)"', CADDYFILE.read_text(encoding="utf-8"))
    assert m, "Caddyfile không có Content-Security-Policy"
    out: dict[str, list[str]] = {}
    for part in m.group(1).split(";"):
        words = part.split()
        if words:
            out[words[0]] = words[1:]
    return out


def test_img_src_allows_blob_for_authenticated_qr_image() -> None:
    img = csp_directives()["img-src"]
    assert "blob:" in img, f"img-src thiếu blob:: {img}"


def test_img_src_allows_no_remote_hosts() -> None:
    img = csp_directives()["img-src"]
    assert set(img) <= {"'self'", "data:", "blob:"}, f"img-src cho phép nguồn lạ: {img}"
