"""Nạp tiền: admin tải ảnh QR + lưu ý; khách thấy ngay ở trang Ví, nhập tên tài khoản chuyển (lưu cho lần sau); admin thấy người chuyển."""

import re
import struct
import zlib

from playwright.sync_api import Browser, BrowserContext, Route, expect

from test_caddy_csp import CADDYFILE
from test_cp1_wallet import login, register


def with_prod_csp(ctx: BrowserContext) -> BrowserContext:
    """Gắn CSP y như Caddy ở production vào mọi trang HTML (E2E không chạy qua Caddy)."""
    csp = re.search(r'Content-Security-Policy\s+"([^"]+)"', CADDYFILE.read_text(encoding="utf-8")).group(1)

    def handle(route: Route) -> None:
        if route.request.resource_type != "document":
            route.continue_()
            return
        resp = route.fetch()
        route.fulfill(response=resp, headers={**resp.headers, "content-security-policy": csp})

    ctx.route("**/*", handle)
    return ctx


def tiny_png() -> bytes:
    """Ảnh PNG 2×2 hợp lệ."""
    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + b"\x00\x00\x00" * 2 for _ in range(2))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 2, 2, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def test_topup_qr_and_sender(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = with_prod_csp(browser.new_context()), with_prod_csp(browser.new_context())
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    try:
        login(admin, stack.base_url, stack.admin_username, stack.admin_password)
        expect(admin).to_have_url(re.compile(r"/admin/"))
        admin.get_by_role("link", name="Ngân hàng").click()
        admin.get_by_label("Ngân hàng").fill("Vietcombank")
        admin.get_by_label("Số tài khoản").fill("0987654321")
        admin.get_by_label("Chủ tài khoản").fill("NGUYEN VAN ADMIN")
        admin.get_by_label("Lưu ý nạp tiền (khách thấy, in đỏ)").fill("Tiền được cộng trong 5-15 phút. Hỗ trợ Zalo 0900000000")
        admin.get_by_role("button", name="Lưu", exact=True).click()
        expect(admin.get_by_text("Đã lưu", exact=True)).to_be_visible()

        # Ảnh không hợp lệ bị chặn; ảnh PNG thật được nhận và xem trước.
        qr_input = admin.get_by_label("Chọn ảnh QR")
        qr_input.set_input_files(files=[{"name": "qr.svg", "mimeType": "image/svg+xml", "buffer": b"<svg/>"}])
        expect(admin.get_by_text("Chỉ nhận ảnh PNG, JPEG hoặc WebP")).to_be_visible()
        expect(admin.get_by_test_id("admin-qr-empty")).to_be_visible()
        qr_input.set_input_files(files=[{"name": "qr.png", "mimeType": "image/png", "buffer": tiny_png()}])
        expect(admin.get_by_text("Đã lưu ảnh QR")).to_be_visible()
        expect(admin.get_by_test_id("admin-qr-preview")).to_be_visible()
        assert admin.get_by_test_id("admin-qr-preview").evaluate("img => img.naturalWidth") == 2
        expect(admin.get_by_role("button", name="Thay ảnh QR")).to_be_visible()

        # Admin chuyển sang trang khách trong cùng phiên (không tải lại trang): QR ở Ví vẫn hiện được.
        admin.get_by_role("link", name="Về trang khách").click()
        admin.get_by_role("link", name="Ví", exact=True).first.click()
        expect(admin.get_by_test_id("topup-qr")).to_be_visible()
        admin.wait_for_function("() => document.querySelector('[data-testid=topup-qr]')?.naturalWidth === 2")
        admin.go_back()
        admin.go_back()
        expect(admin.get_by_test_id("admin-qr-preview")).to_be_visible()
        admin.wait_for_function("() => document.querySelector('[data-testid=admin-qr-preview]')?.naturalWidth === 2")

        # Khách vào Ví: thấy ngay tài khoản nhận tiền, QR, hạn mức, lưu ý, hạng và tổng đã nạp.
        username, _ = register(customer, stack.base_url)
        customer.goto(f"{stack.base_url}/vi")
        account = customer.get_by_test_id("receiving-account")
        expect(account).to_contain_text("0987654321")
        expect(account).to_contain_text("NGUYEN VAN ADMIN")
        expect(customer.get_by_test_id("topup-qr")).to_be_visible()
        customer.wait_for_function("() => document.querySelector('[data-testid=topup-qr]')?.naturalWidth === 2")
        expect(customer.get_by_test_id("topup-notice")).to_have_text("Tiền được cộng trong 5-15 phút. Hỗ trợ Zalo 0900000000")
        expect(customer.get_by_text("Nạp tối thiểu")).to_contain_text("10.000đ")
        expect(customer.get_by_test_id("wallet-tier")).to_have_text("Thường")
        expect(customer.get_by_test_id("wallet-total-topup")).to_have_text("0đ")

        # Lần 1: tên bắt buộc (nút tắt khi trống), chọn ngân hàng, lưu cho lần sau (mặc định).
        expect(customer.get_by_role("button", name="Tạo yêu cầu nạp")).to_be_disabled()
        customer.get_by_label("Số tiền (đ)").fill("50.000")
        customer.get_by_label("Tên tài khoản chuyển tiền").fill("PHAN VAN KHACH")
        customer.get_by_label("Ngân hàng chuyển (không bắt buộc)").select_option("MB Bank")
        customer.get_by_role("button", name="Tạo yêu cầu nạp").click()
        code_el = customer.get_by_test_id("topup-code")
        # Khung hướng dẫn chuyển khoản có luôn mã QR (như smm17), ảnh tải được thật.
        expect(customer.get_by_test_id("transfer-qr")).to_be_visible()
        customer.wait_for_function("() => document.querySelector('[data-testid=transfer-qr]')?.naturalWidth === 2")
        expect(code_el).to_have_text(re.compile(r"^NAP[A-Z2-7]{6}$"))
        code1 = code_el.inner_text()
        expect(customer.get_by_text("Lưu ý: nhập ĐÚNG nội dung")).to_contain_text(code1)
        expect(customer.get_by_role("button", name="Sao chép nội dung")).to_be_visible()
        expect(customer.get_by_test_id("my-topups")).to_contain_text("PHAN VAN KHACH · MB Bank")

        # Lần 2 (tải lại trang): tên và ngân hàng tự điền.
        customer.reload()
        expect(customer.get_by_label("Tên tài khoản chuyển tiền")).to_have_value("PHAN VAN KHACH")
        expect(customer.get_by_label("Ngân hàng chuyển (không bắt buộc)")).to_have_value("MB Bank")
        customer.get_by_label("Số tiền (đ)").fill("20.000")
        customer.get_by_role("button", name="Tạo yêu cầu nạp").click()
        expect(customer.get_by_test_id("topup-code")).not_to_have_text(code1)

        # Admin tìm theo tên người chuyển, thấy cột người chuyển, duyệt lần 1.
        admin.get_by_role("link", name="Nạp tiền").click()
        admin.get_by_label("Tìm mã nạp / tên đăng nhập / người chuyển").fill("phan van khach")
        admin.get_by_role("button", name="Lọc").click()
        row = admin.get_by_test_id(f"topup-row-{code1}")
        expect(row.get_by_test_id("topup-sender")).to_contain_text("PHAN VAN KHACH")
        expect(row.get_by_test_id("topup-sender")).to_contain_text("MB Bank")
        row.get_by_role("button", name="Duyệt").click()
        dialog = admin.get_by_role("dialog")
        expect(dialog).to_contain_text("Người chuyển: PHAN VAN KHACH (MB Bank)")
        dialog.get_by_role("button", name="Duyệt và cộng tiền").click()
        expect(dialog).to_be_hidden()

        # Khách: tổng đã nạp + tổng đã duyệt trong lịch sử.
        customer.reload()
        expect(customer.get_by_test_id("balance")).to_have_text("50.000đ")
        expect(customer.get_by_test_id("wallet-total-topup")).to_have_text("50.000đ")
        expect(customer.get_by_test_id("topup-approved-total")).to_have_text("50.000đ")
        expect(customer.get_by_test_id("my-topups").locator("tr")).to_have_count(2)

        # Lọc ngày tương lai: không có yêu cầu, tổng 0đ.
        customer.get_by_label("Từ ngày").fill("2099-01-01")
        expect(customer.get_by_text("Chưa có yêu cầu nạp nào")).to_be_visible()
        expect(customer.get_by_test_id("topup-approved-total")).to_have_text("0đ")
        customer.get_by_role("button", name="Bỏ lọc").click()
        expect(customer.get_by_test_id("my-topups").locator("tr")).to_have_count(2)

        # Admin xoá ảnh QR: khách chỉ còn thấy số tài khoản.
        admin.get_by_role("link", name="Ngân hàng").click()
        admin.get_by_role("button", name="Xoá ảnh").click()
        admin.get_by_role("dialog").get_by_role("button", name="Xoá ảnh").click()
        expect(admin.get_by_test_id("admin-qr-empty")).to_be_visible()
        customer.reload()
        expect(customer.get_by_test_id("receiving-account")).to_contain_text("0987654321")
        expect(customer.get_by_test_id("topup-qr")).to_have_count(0)
    finally:
        admin_ctx.close()
        customer_ctx.close()
