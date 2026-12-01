"""CP5: tổng quan, cài đặt (tên website, liên hệ, ngưỡng dừng), cảnh báo đi Telegram giả."""

import re
import secrets

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import login, register
from test_cp2_catalog import admin_go
from test_cp3_orders import credit, setup_package, until


def fill_settings(admin: Page, **values: str) -> None:
    admin_go(admin, "Cài đặt")
    for label, value in values.items():
        field = admin.get_by_label(label, exact=True)
        field.fill(value)
    admin.get_by_role("button", name="Lưu cài đặt").click()
    expect(admin.get_by_text("Đã lưu")).to_be_visible()


def test_dashboard_settings_and_telegram(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    setup_package(admin, stack, service_id=8501, name="View TikTok CP5", category="View CP5")  # 0,05đ / đơn vị

    # 1. Đổi tên website + liên hệ → khách thấy ở đầu trang và chân trang.
    fill_settings(admin, **{"Tên website": "Like Nhanh E2E", "Số điện thoại": "0901 234 567",
                            "Email hỗ trợ": "hotro@likenhanh.test"})
    username, _ = register(customer, stack.base_url)
    expect(customer.get_by_test_id("site-name")).to_have_text("Like Nhanh E2E")
    expect(customer.get_by_test_id("site-footer")).to_contain_text("0901 234 567")
    expect(customer.get_by_test_id("site-footer")).to_contain_text("hotro@likenhanh.test")
    credit(admin, username, "100.000")

    # 2. Một đơn → Tổng quan có doanh thu và số đơn.
    customer.goto(f"{stack.base_url}/dich-vu")
    pkg = customer.locator("[data-testid^=shop-package-]", has_text="View TikTok CP5").first
    pkg.get_by_role("button", name="Đặt đơn").click()
    dialog = customer.get_by_role("dialog")
    dialog.get_by_label("Link").fill(f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}")
    dialog.get_by_label("Số lượng").fill("2000")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_contain_text("100đ")
    dialog.get_by_role("button", name="Đặt tiếp").click()

    admin_go(admin, "Tổng quan")
    expect(admin).to_have_url(re.compile(r"/admin/tong-quan$"))
    expect(admin.get_by_test_id("tile-orders")).to_contain_text(re.compile(r"Đơn hôm nay[1-9]"))
    expect(admin.get_by_test_id("tile-revenue")).to_contain_text("đ")
    expect(admin.get_by_role("img", name="Doanh thu mỗi ngày (đ)")).to_be_visible()
    expect(admin.get_by_test_id("orders-by-day")).to_be_visible()

    # 3. Ngưỡng dừng cao hơn số dư đối tác → khách đặt đơn bị "Dịch vụ đang bảo trì"; cảnh báo số dư đi Telegram.
    fill_settings(admin, **{"Ngưỡng cảnh báo (đ)": "9000000", "Ngưỡng dừng nhận đơn (đ)": "5000000"})
    admin_go(admin, "Đối tác")
    admin.get_by_role("button", name="Kiểm tra kết nối").click()  # đo lại → dưới ngưỡng → cảnh báo
    expect(admin.get_by_test_id("partner-balance")).to_contain_text("2.500.000đ")

    customer.goto(f"{stack.base_url}/dich-vu")
    pkg.get_by_role("button", name="Đặt đơn").click()
    dialog = customer.get_by_role("dialog")
    dialog.get_by_label("Link").fill(f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}")
    dialog.get_by_label("Số lượng").fill("1000")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_role("alert")).to_contain_text("Dịch vụ đang bảo trì")

    def telegram_has_balance_alert() -> bool:
        return any("Like Nhanh E2E" in (m["text"] or "") and "dưới ngưỡng dừng" in (m["text"] or "")
                   for m in stack.telegram_messages())
    until(telegram_has_balance_alert, "cảnh báo số dư đi Telegram")
    assert all(m["chat_id"] == "-100777" for m in stack.telegram_messages())

    # Khôi phục ngưỡng để không ảnh hưởng luồng khác.
    fill_settings(admin, **{"Ngưỡng dừng nhận đơn (đ)": "20000", "Ngưỡng cảnh báo (đ)": "200000",
                            "Tên website": "viplikesub"})
    admin_ctx.close()
    customer_ctx.close()
