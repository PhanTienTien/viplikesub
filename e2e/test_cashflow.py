"""Trang Dòng tiền của khách: mọi khoản cộng / trừ ví, chi tiết đơn, lọc ngày / thao tác, tổng cộng / tổng trừ,
bấm mã đơn mở đúng đơn ở trang Đơn hàng."""

import re
from datetime import datetime, timedelta, timezone

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import register
from test_cp3_orders import credit, setup_package

SERVICE_ID = 8901
NAME = "View dòng tiền"


def place(customer: Page, base_url: str, link: str, quantity: str) -> None:
    customer.goto(f"{base_url}/dich-vu")
    pkg = customer.locator("[data-testid^=shop-package-]", has_text=NAME).first
    pkg.get_by_role("button", name="Đặt đơn").click()
    dialog = customer.get_by_role("dialog")
    dialog.get_by_label("Link").fill(link)
    dialog.get_by_label("Số lượng").fill(quantity)
    expect(dialog.get_by_test_id("quote-total")).not_to_have_text("—")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_be_visible()
    dialog.get_by_role("button", name="Đặt tiếp").click()


def test_cashflow_page(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    try:
        setup_package(admin, stack, service_id=SERVICE_ID, name=NAME, category="View dòng tiền")
        username, _ = register(customer, stack.base_url)
        credit(admin, username, "100.000")
        place(customer, stack.base_url, "https://www.tiktok.com/@e2e/video/dongtien1", "1000")  # 1000 × 0,05đ = 50đ

        # Trang Ví chỉ còn liên kết sang Dòng tiền.
        customer.goto(f"{stack.base_url}/vi")
        expect(customer.get_by_test_id("cashflow")).to_have_count(0)
        customer.get_by_role("main").get_by_role("link", name="Dòng tiền", exact=True).click()
        expect(customer).to_have_url(re.compile(r"/dong-tien$"))

        rows = customer.get_by_test_id("cashflow").locator("tr")
        expect(rows).to_have_count(2)
        order_row = rows.nth(0)
        expect(order_row).to_contain_text("Đặt đơn")
        expect(order_row).to_contain_text(NAME)
        expect(order_row).to_contain_text("SL 1.000")
        expect(order_row).to_contain_text("−50đ")
        expect(order_row).to_contain_text("99.950đ")
        expect(rows.nth(1)).to_contain_text("Cộng tiền")
        expect(rows.nth(1)).to_contain_text("Nạp thử E2E")
        expect(rows.nth(1)).to_contain_text("+100.000đ")
        expect(customer.get_by_test_id("cashflow-credit")).to_have_text("+100.000đ")
        expect(customer.get_by_test_id("cashflow-debit")).to_have_text("−50đ")

        # Lọc theo thao tác.
        customer.get_by_label("Thao tác").select_option(label="Đặt đơn")
        expect(rows).to_have_count(1)
        expect(customer.get_by_test_id("cashflow-credit")).to_have_text("0đ")
        expect(customer.get_by_test_id("cashflow-debit")).to_have_text("−50đ")
        customer.get_by_role("button", name="Bỏ lọc").click()
        expect(rows).to_have_count(2)

        # Lọc theo ngày (giờ Việt Nam): hôm qua không có gì; ngày bắt đầu sau ngày kết thúc bị báo lỗi.
        today = datetime.now(timezone(timedelta(hours=7))).date()
        yesterday = (today - timedelta(days=1)).isoformat()
        customer.get_by_label("Đến ngày").fill(yesterday)
        expect(customer.get_by_text("Không có biến động nào khớp bộ lọc")).to_be_visible()
        expect(customer.get_by_test_id("cashflow-credit")).to_have_text("0đ")
        customer.get_by_label("Từ ngày").fill(today.isoformat())
        expect(customer.get_by_text("Ngày bắt đầu phải trước ngày kết thúc")).to_be_visible()
        customer.get_by_label("Đến ngày").fill(today.isoformat())
        expect(rows).to_have_count(2)

        # Bấm mã đơn: trang Đơn hàng chỉ hiện đúng đơn đó, có đường quay lại tất cả.
        link = order_row.locator("[data-testid^=cashflow-order-]")
        order_id = link.inner_text().lstrip("#")
        link.click()
        expect(customer).to_have_url(re.compile(rf"/don-hang\?ma={order_id}$"))
        expect(customer.get_by_test_id("orders-only")).to_contain_text(f"#{order_id}")
        expect(customer.get_by_test_id("orders").locator("tr")).to_have_count(1)
        expect(customer.get_by_test_id(f"order-row-{order_id}")).to_contain_text(NAME)
        customer.get_by_role("link", name="Xem tất cả đơn").click()
        expect(customer).to_have_url(re.compile(r"/don-hang$"))
        expect(customer.get_by_test_id("orders-only")).to_have_count(0)
    finally:
        admin_ctx.close()
        customer_ctx.close()
