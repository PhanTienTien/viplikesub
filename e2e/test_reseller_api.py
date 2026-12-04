"""API bán lại: tài liệu công khai, admin bật + cấp quyền, khách tạo key, đặt đơn qua /api/v2, thu hồi key."""

import json
import secrets
import urllib.parse
import urllib.request

from playwright.sync_api import Browser, expect

from test_cp1_wallet import register
from test_cp2_catalog import admin_go
from test_cp3_orders import balance_text, credit, partner_id_for, setup_package, until


def call(base_url: str, key: str, **params: str) -> dict | list:
    data = urllib.parse.urlencode({"key": key, **params}).encode()
    with urllib.request.urlopen(f"{base_url}/api/v2", data=data, timeout=20) as r:
        return json.load(r)


def confirm(page, button: str) -> None:
    dialog = page.get_by_role("dialog")
    submit = dialog.get_by_role("button", name=button)
    expect(submit).to_be_disabled()
    dialog.get_by_label("Lý do").fill("E2E")
    submit.click()
    expect(dialog).to_be_hidden()


def test_reseller_api(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()

    # Chưa đăng nhập vẫn đọc được tài liệu, không lộ đối tác, 360 px không tràn ngang.
    customer.set_viewport_size({"width": 360, "height": 740})
    customer.goto(f"{stack.base_url}/api-docs")
    expect(customer.get_by_role("heading", name="Tài liệu API")).to_be_visible()
    expect(customer.get_by_test_id("api-info")).to_contain_text(f"{stack.base_url}/api/v2")
    expect(customer.get_by_test_id("api-info")).to_contain_text("để lấy key")
    expect(customer.get_by_test_id("api-services")).to_be_visible()
    menu = customer.get_by_role("navigation", name="Mục tài liệu API")
    for name, a in (("Add order", "add"), ("Order status", "status"), ("Multiple orders status", "multi-status"),
                    ("Create refill", "refill"), ("Create multiple refill", "multi-refill"), ("Refill status", "refill-status"),
                    ("Multiple refill status", "multi-refill-status"), ("Balance", "balance"), ("Errors", "errors"),
                    ("Services", "services")):
        menu.get_by_role("link", name=name, exact=True).click()
        expect(customer.get_by_test_id(f"api-{a}")).to_be_visible()
        expect(customer.locator("[data-testid^=api-]:not([data-testid=api-info])")).to_have_count(1)
        assert "smm17" not in customer.content().lower()
        assert customer.evaluate("document.documentElement.scrollWidth <= window.innerWidth"), name
    menu.get_by_role("link", name="Add order").click()
    expect(customer.get_by_test_id("api-add")).to_contain_text("quantity")
    customer.get_by_label("Type").select_option("Custom Comments")
    expect(customer.get_by_test_id("api-add")).to_contain_text("comments")
    expect(customer.get_by_role("cell", name="quantity", exact=True)).to_have_count(0)
    customer.reload()  # mục đang xem nằm trên URL
    expect(customer.get_by_test_id("api-add")).to_be_visible()
    customer.set_viewport_size({"width": 1280, "height": 800})

    setup_package(admin, stack, service_id=8901, name="View TikTok qua API", category="View API")
    username, _ = register(customer, stack.base_url)
    credit(admin, username, "100.000")
    customer.goto(f"{stack.base_url}/api-docs")
    card = customer.get_by_test_id("api-key-card")
    expect(card).to_contain_text("API đang tạm tắt")
    expect(card).to_contain_text("chưa được cấp quyền")
    expect(card.get_by_role("button")).to_have_count(0)

    admin_go(admin, "Người dùng")
    row = admin.get_by_test_id(f"user-row-{username}")
    row.get_by_role("button", name="Cấp API").click()
    confirm(admin, "Xác nhận")
    expect(row).to_contain_text("Đã cấp quyền")

    customer.reload()
    card.get_by_role("button", name="Tạo key").click()
    key = customer.get_by_test_id("api-key").inner_text()
    assert key.startswith("vls_")
    customer.reload()
    expect(card).to_contain_text(f"…{key[-4:]}")
    assert key not in customer.content()

    assert call(stack.base_url, key, action="balance") == {"error": "API is disabled"}
    admin_go(admin, "Cài đặt")
    admin.get_by_test_id("reseller-card").get_by_role("button", name="Bật API").click()
    confirm(admin, "Bật API")
    expect(admin.get_by_test_id("reseller-card")).to_contain_text("Đang bật")
    assert call(stack.base_url, key, action="balance") == {"balance": "100000.00", "currency": "VND"}

    svc = [s for s in call(stack.base_url, key, action="services") if "qua API" in s["name"]][0]
    link = f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}"
    body = {"action": "add", "service": svc["service"], "link": link, "quantity": "1000", "request_id": "e2e-1"}
    order = call(stack.base_url, key, **body)
    assert call(stack.base_url, key, **body) == order
    pid = partner_id_for(stack, link)
    assert len([o for o in stack.partner_orders() if o["link"] == link]) == 1
    stack.control(statuses={pid: {"charge": "21", "start_count": "10", "status": "Partial", "remains": "400"}})
    until(lambda: call(stack.base_url, key, action="status", order=order["order"])["status"] == "Partial", "đơn API Partial")
    st = call(stack.base_url, key, action="status", order=order["order"])
    assert st["charge"] == "30.00" and st["remains"] == "400"
    assert balance_text(customer, stack.base_url) == "99.970đ"

    admin_go(admin, "Người dùng")
    row.get_by_role("button", name="Thu hồi key").click()
    confirm(admin, "Xác nhận")
    expect(row).to_contain_text("Đã cấp quyền")
    assert call(stack.base_url, key, action="balance") == {"error": "Invalid API key"}

    # Trả về mặc định TẮT cho các test khác.
    admin_go(admin, "Cài đặt")
    admin.get_by_test_id("reseller-card").get_by_role("button", name="Tắt API").click()
    confirm(admin, "Tắt API")
    admin_ctx.close()
    customer_ctx.close()
