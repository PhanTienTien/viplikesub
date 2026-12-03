"""Trang Hỗ trợ: khách gửi yêu cầu xem xét đơn, admin thấy trạng thái smm17 và trả lời; khách không thấy gì của đối tác."""

import re
import secrets

from playwright.sync_api import Browser, expect

from test_cp1_wallet import register
from test_cp2_catalog import admin_go
from test_cp3_orders import balance_text, credit, partner_id_for, place_order, setup_package, until


def test_support_request(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    setup_package(admin, stack, service_id=8801, name="View TikTok nhanh hỗ trợ", category="View hỗ trợ")
    username, _ = register(customer, stack.base_url)
    credit(admin, username, "100.000")

    link = f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}"
    place_order(customer, stack.base_url, link, "1000")
    pid = partner_id_for(stack, link)
    stack.control(statuses={pid: {"charge": "21", "start_count": "10", "status": "In progress", "remains": "400"}})

    customer.goto(f"{stack.base_url}/ho-tro")
    contact = customer.get_by_test_id("support-contact")
    for label in ("Điện thoại", "Zalo", "Email", "Kênh khác"):
        expect(contact).to_contain_text(label)
    row = customer.locator("[data-testid^=support-row-]").first
    until(lambda: row.count() == 1 and "Đang chạy" in row.inner_text(), "đơn đang chạy ở trang hỗ trợ", page=customer)
    order_id = row.get_attribute("data-testid").removeprefix("support-row-")
    row.get_by_role("button", name="Gửi yêu cầu").click()
    dialog = customer.get_by_role("dialog")
    expect(dialog.get_by_role("button", name="Gửi", exact=True)).to_be_disabled()
    dialog.get_by_label("Nội dung").fill("Đơn chạy chậm quá")
    dialog.get_by_role("button", name="Gửi", exact=True).click()
    expect(row).to_contain_text("Đơn chạy chậm quá")
    expect(row).to_contain_text("Yêu cầu: chờ xử lý")
    expect(row.get_by_role("button")).to_have_count(0)

    admin_go(admin, "Hỗ trợ")
    req = admin.get_by_test_id(f"support-request-{order_id}")
    until(lambda: req.count() == 1 and "In progress" in req.inner_text(), "trạng thái smm17", page=admin)
    expect(req).to_contain_text(pid)
    expect(req).to_contain_text("8801")
    req.get_by_role("button", name="Trả lời").click()
    dialog = admin.get_by_role("dialog")
    submit = dialog.get_by_role("button", name="Trả lời và đóng")
    expect(submit).to_be_disabled()
    dialog.get_by_label("Nội dung trả lời").fill("smm17 đang chạy")
    submit.click()
    expect(dialog).to_contain_text("Vui lòng xác nhận")
    dialog.get_by_label("Tôi đã kiểm tra đơn này").check()
    submit.click()
    expect(dialog).to_contain_text("không nêu tên đối tác")
    expect(dialog.get_by_role("alert")).to_be_visible()
    dialog.get_by_label("Nội dung trả lời").fill("Đơn vẫn đang chạy, vui lòng chờ")
    submit.click()
    expect(dialog).to_be_hidden()
    expect(req).to_have_count(0)  # bộ lọc mặc định: chờ xử lý

    customer.reload()
    expect(row).to_contain_text("Trả lời: Đơn vẫn đang chạy, vui lòng chờ")
    expect(row).to_contain_text("Yêu cầu: đã xử lý")
    text = customer.locator("body").inner_text().lower()
    assert "smm17" not in text and "in progress" not in text and pid not in customer.locator("main").inner_text()
    assert balance_text(customer, stack.base_url) == "99.950đ"

    # 360 px: dạng thẻ, không tràn ngang.
    customer.set_viewport_size({"width": 360, "height": 740})
    customer.goto(f"{stack.base_url}/ho-tro")
    expect(customer.get_by_test_id(f"support-card-{order_id}")).to_be_visible()
    assert customer.evaluate("document.documentElement.scrollWidth <= window.innerWidth")

    # Đơn hoàn thành thì rời khỏi bảng.
    stack.control(statuses={pid: {"charge": "21", "start_count": "10", "status": "Completed", "remains": "0"}})
    card = customer.get_by_test_id(f"support-card-{order_id}")
    until(lambda: card.count() == 0, "đơn hoàn thành rời bảng", page=customer)
    expect(customer.get_by_text(re.compile("Không có đơn nào cần xem xét"))).to_be_visible()

    admin_ctx.close()
    customer_ctx.close()
