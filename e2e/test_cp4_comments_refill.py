"""CP4: đặt đơn Custom Comments (số lượng = số dòng, comments gửi đúng) và bảo hành đơn đã hoàn thành."""

import re
import secrets

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import login, register
from test_cp2_catalog import admin_go, reload_catalog, svc
from test_cp3_orders import balance_text, credit, partner_id_for, until

CC_ID, REFILL_ID = 9001, 9002


def import_and_activate(admin: Page, stack) -> None:
    cc = svc(CC_ID, "Bình luận Facebook tuỳ chọn", "Custom Comments", "2500", 2, 10, False)
    rf = svc(REFILL_ID, "Follow Facebook bảo hành", "Default", "1000", 100, 10000, True)
    stack.control(reset=True, services=[cc, rf], balance="2500000")
    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin/"))
    admin_go(admin, "Đối tác")
    admin.get_by_role("button", name="Kiểm tra kết nối").click()
    expect(admin.get_by_test_id("partner-balance")).to_contain_text("2.500.000đ")

    admin_go(admin, "Danh mục")
    admin.get_by_role("button", name="Thêm danh mục").click()
    dialog = admin.get_by_role("dialog")
    dialog.get_by_label("Nền tảng").fill("Facebook")
    dialog.get_by_label("Tên danh mục").fill("Bình luận & follow")
    dialog.get_by_role("button", name="Lưu").click()
    expect(admin.get_by_role("cell", name="Bình luận & follow")).to_be_visible()

    reload_catalog(admin)
    expect(admin.get_by_test_id("refresh-result")).to_contain_text("thành công")
    admin.get_by_label(f"Chọn dịch vụ {CC_ID}").check()
    admin.get_by_label(f"Chọn dịch vụ {REFILL_ID}").check()
    admin.get_by_label("Vào danh mục web").select_option(label="Facebook · Bình luận & follow")
    admin.get_by_role("button", name="Nhập thành sản phẩm").click()
    expect(admin.get_by_test_id("import-result")).to_contain_text("Đã nhập 2")

    admin_go(admin, "Sản phẩm & gói")
    for sid in (CC_ID, REFILL_ID):
        row = admin.get_by_test_id(f"package-row-{sid}")
        row.get_by_role("button", name="Bật bán").click()
        expect(row).to_contain_text("Đang bán")


def open_order_form(customer: Page, base_url: str, name: str):
    customer.goto(f"{base_url}/dich-vu")
    pkg = customer.locator("[data-testid^=shop-package-]", has_text=name).first
    pkg.get_by_role("button", name="Đặt đơn").click()
    return customer.get_by_role("dialog")


def test_custom_comments_and_refill(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    import_and_activate(admin, stack)
    username, _ = register(customer, stack.base_url)
    credit(admin, username, "100.000")

    # 1. Custom Comments: 3 dòng (bỏ dòng trống) × 3,25đ = 9,75đ.
    link_cc = f"https://www.facebook.com/post/{secrets.token_hex(4)}"
    dialog = open_order_form(customer, stack.base_url, "Bình luận Facebook tuỳ chọn")
    expect(dialog.get_by_label("Số lượng")).to_have_count(0)
    dialog.get_by_label("Link").fill(link_cc)
    dialog.get_by_label("Bình luận (mỗi dòng 1 bình luận)").fill("Hay quá\n\n  Cảm ơn shop  \nỦng hộ nhé")
    expect(dialog.get_by_test_id("comment-count")).to_contain_text("3 bình luận")
    expect(dialog.get_by_test_id("quote-total")).to_have_text("9,75đ")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_contain_text("9,75đ")
    dialog.get_by_role("button", name="Đặt tiếp").click()
    assert balance_text(customer, stack.base_url) == "99.990,25đ"

    partner_id_for_cc = None
    def got_cc() -> bool:
        nonlocal partner_id_for_cc
        for o in stack.partner_orders():
            if o["link"] == link_cc:
                partner_id_for_cc = o
                return True
        return False
    until(got_cc, "đối tác nhận đơn bình luận")
    assert partner_id_for_cc["quantity"] == "3"
    assert partner_id_for_cc["comments"] == "Hay quá\nCảm ơn shop\nỦng hộ nhé"

    # 2. Bảo hành: đơn dịch vụ có bảo hành, đối tác báo Completed.
    link_rf = f"https://www.facebook.com/profile/{secrets.token_hex(4)}"
    dialog = open_order_form(customer, stack.base_url, "Follow Facebook bảo hành")
    dialog.get_by_label("Link").fill(link_rf)
    dialog.get_by_label("Số lượng").fill("100")
    expect(dialog.get_by_test_id("quote-total")).to_have_text("130đ")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_be_visible()
    dialog.get_by_role("button", name="Đặt tiếp").click()
    pid = partner_id_for(stack, link_rf)
    stack.control(statuses={pid: {"status": "Completed", "remains": "0", "start_count": "5", "charge": "100"}})

    customer.goto(f"{stack.base_url}/don-hang")
    row = customer.locator("[data-testid^=order-row-]", has_text=link_rf)
    until(lambda: "Hoàn thành" in row.inner_text(), "đơn hoàn thành", page=customer)
    before = balance_text(customer, stack.base_url)

    customer.goto(f"{stack.base_url}/don-hang")
    row.get_by_role("button", name="Bảo hành").click()
    expect(row).to_contain_text("Đã gửi bảo hành")
    expect(row.get_by_role("button", name="Bảo hành")).to_have_count(0)
    expect(row).to_contain_text("Bảo hành được sau")
    assert any(r["order"] == pid for r in stack.partner_refills())
    assert balance_text(customer, stack.base_url) == before  # bảo hành không đụng ví

    # 3. Đơn khác: đối tác từ chối bảo hành → khách thấy lý do, số dư không đổi.
    link_rj = f"https://www.facebook.com/profile/{secrets.token_hex(4)}"
    dialog = open_order_form(customer, stack.base_url, "Follow Facebook bảo hành")
    dialog.get_by_label("Link").fill(link_rj)
    dialog.get_by_label("Số lượng").fill("100")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_be_visible()
    dialog.get_by_role("button", name="Đặt tiếp").click()
    pid_rj = partner_id_for(stack, link_rj)
    stack.control(statuses={pid_rj: {"status": "Completed", "remains": "0"}}, refill_error="Refill not available yet")
    customer.goto(f"{stack.base_url}/don-hang")
    row_rj = customer.locator("[data-testid^=order-row-]", has_text=link_rj)
    until(lambda: "Hoàn thành" in row_rj.inner_text(), "đơn thứ ba hoàn thành", page=customer)
    before_rj = balance_text(customer, stack.base_url)
    customer.goto(f"{stack.base_url}/don-hang")
    row_rj.get_by_role("button", name="Bảo hành").click()
    expect(row_rj).to_contain_text("Bảo hành bị từ chối")
    expect(row_rj).to_contain_text("Refill not available yet")
    expect(row_rj).not_to_contain_text("đối tác")
    assert balance_text(customer, stack.base_url) == before_rj
    stack.control(refill_error=None)

    # 4. Đơn bình luận không có bảo hành: không có nút.
    customer.goto(f"{stack.base_url}/don-hang")
    cc_row = customer.locator("[data-testid^=order-row-]", has_text=link_cc)
    expect(cc_row.get_by_role("button", name="Bảo hành")).to_have_count(0)

    # Admin thấy yêu cầu bảo hành.
    admin_go(admin, "Bảo hành")
    expect(admin.get_by_role("main")).to_contain_text("Đã gửi bảo hành")
    admin_ctx.close()
    customer_ctx.close()
