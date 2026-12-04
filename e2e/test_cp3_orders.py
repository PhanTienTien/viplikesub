"""CP3: khách đặt đơn giá < 1đ, worker gửi, đồng bộ Partial hoàn tiền; admin xử lý đơn cần kiểm tra (hoàn tiền, gắn mã)."""

import re
import secrets
import time

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import login, register
from test_cp2_catalog import admin_go, reload_catalog, svc

SERVICE_ID = 8001


def until(check, what: str, timeout: float = 30.0, page: Page | None = None) -> None:
    """Chờ worker nền: tải lại trang tới khi điều kiện đúng."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        if page is not None:
            page.wait_for_load_state("networkidle")
        if check():
            return
        time.sleep(1.5)
        if page is not None:
            page.reload()
    detail = f" — url={page.url}\n{page.locator('main').inner_text()[:1500]}" if page is not None else ""
    raise AssertionError(f"Hết thời gian chờ: {what}{detail}")


def setup_package(admin: Page, stack, service_id: int = SERVICE_ID, name: str = "View TikTok nhanh",
                  category: str = "View video") -> None:
    stack.control(reset=True, services=[svc(service_id, name, "Default", "35", 100, 100000, False)],
                  balance="2500000")
    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin/"))
    admin_go(admin, "Đối tác")
    admin.get_by_role("button", name="Kiểm tra kết nối").click()
    expect(admin.get_by_test_id("partner-balance")).to_contain_text("2.500.000đ")

    admin_go(admin, "Danh mục")
    admin.get_by_role("button", name="Thêm danh mục").click()
    dialog = admin.get_by_role("dialog")
    dialog.get_by_label("Nền tảng").fill("TikTok")
    dialog.get_by_label("Tên danh mục").fill(category)
    dialog.get_by_role("button", name="Lưu").click()
    expect(admin.get_by_role("cell", name=category)).to_be_visible()

    reload_catalog(admin)
    expect(admin.get_by_test_id("refresh-result")).to_contain_text("thành công")
    admin.get_by_label(f"Chọn dịch vụ {service_id}").check()
    admin.get_by_label("Vào danh mục web").select_option(label=f"TikTok · {category}")
    admin.get_by_role("button", name="Nhập thành sản phẩm").click()
    expect(admin.get_by_test_id("import-result")).to_contain_text("Đã nhập 1")

    admin_go(admin, "Sản phẩm & gói")
    row = admin.get_by_test_id(f"package-row-{service_id}")
    row.get_by_role("button", name="Bật bán").click()
    expect(row).to_contain_text("Đang bán")


def credit(admin: Page, username: str, amount: str) -> None:
    admin_go(admin, "Người dùng")
    row = admin.get_by_test_id(f"user-row-{username}")
    row.get_by_role("button", name="Cộng", exact=True).click()
    dialog = admin.get_by_role("dialog")
    dialog.get_by_label("Số tiền (đ)").fill(amount)
    dialog.get_by_label("Lý do").fill("Nạp thử E2E")
    dialog.get_by_role("button", name="Xác nhận").click()
    expect(row).to_contain_text(f"{amount}đ")


def place_order(customer: Page, base_url: str, link: str, quantity: str) -> None:
    customer.goto(f"{base_url}/dich-vu")
    pkg = customer.locator("[data-testid^=shop-package-]", has_text="View TikTok nhanh").first
    expect(pkg).to_contain_text("50đ")  # giá / 1000 lượt
    expect(pkg).to_contain_text("0,05đ / lượt")
    pkg.get_by_role("button", name="Đặt đơn").click()
    dialog = customer.get_by_role("dialog")
    dialog.get_by_label("Link").fill(link)
    dialog.get_by_label("Số lượng").fill(quantity)
    expect(dialog.get_by_test_id("quote-total")).not_to_have_text("—")
    dialog.get_by_role("button", name="Đặt đơn").click()
    expect(dialog.get_by_test_id("order-done")).to_be_visible()
    dialog.get_by_role("button", name="Đặt tiếp").click()


def partner_id_for(stack, link: str) -> str:
    holder: dict = {}

    def found() -> bool:
        for o in stack.partner_orders():
            if o["link"] == link:
                holder["o"] = o
                return True
        return False

    until(found, "đối tác nhận đơn")
    o = holder["o"]
    # Chỉ gửi đúng các tham số cho phép; ghi chú của khách không bao giờ đi ra ngoài.
    assert o["params"] == ["action", "key", "link", "quantity", "service"], o["params"]
    return o["order"]


def balance_text(page: Page, base_url: str) -> str:
    page.goto(f"{base_url}/vi")
    el = page.get_by_test_id("balance")
    expect(el).not_to_have_text("…")
    return el.inner_text()


def test_order_partial_refund_and_review(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    setup_package(admin, stack)

    username, _ = register(customer, stack.base_url)
    credit(admin, username, "100.000")

    # 1. Đặt đơn 1000 lượt × 0,05đ = 50đ; đối tác báo Partial còn 400 → hoàn 20đ.
    link1 = f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}"
    place_order(customer, stack.base_url, link1, "1000")
    assert balance_text(customer, stack.base_url) == "99.950đ"
    pid1 = partner_id_for(stack, link1)

    customer.goto(f"{stack.base_url}/don-hang")
    first = customer.get_by_test_id("orders").locator("tr").first
    until(lambda: "Đang chạy" in first.inner_text(), "đơn đang chạy", page=customer)
    stack.control(statuses={pid1: {"charge": "21", "start_count": "10", "status": "Partial", "remains": "400"}})
    until(lambda: "Hoàn một phần" in first.inner_text(), "đơn hoàn một phần", page=customer)
    expect(first).to_contain_text("Đã hoàn 20đ")
    assert balance_text(customer, stack.base_url) == "99.970đ"

    # Admin thấy số ban đầu, giá vốn đối tác báo và lãi = (50 − 20) − 21 = 9đ.
    admin_go(admin, "Đơn hàng")
    row1 = admin.locator("[data-testid^=admin-order-]", has_text=link1)
    expect(row1.get_by_test_id("start-count")).to_have_text("ban đầu 10")
    expect(row1.get_by_test_id("partner-charge")).to_have_text("21đ")
    expect(row1.get_by_test_id("order-profit")).to_have_text("lãi +9đ")

    # Mỗi đơn mới có đúng 1 tin Telegram cho admin, kèm mã smm17, khách và link.
    def order_notices() -> list[str]:
        return [m.get("text", "") for m in stack.telegram_messages()
                if "Đơn mới #" in m.get("text", "") and link1 in m.get("text", "")]
    until(lambda: len(order_notices()) == 1, "tin đơn mới đi Telegram", page=admin)
    text = order_notices()[0]
    assert f"Đã gửi, mã smm17 {pid1}" in text and f"Khách: {username}" in text and "Số lượng: 1.000" in text, text

    # Trang Cảnh báo: mặc định ẩn tin đơn mới, chọn "Chỉ tin đơn mới" thì thấy.
    admin_go(admin, "Cảnh báo")
    expect(admin.get_by_label("Hiển thị")).to_have_value("OTHERS")
    expect(admin.get_by_text(link1)).to_have_count(0)
    admin.get_by_label("Hiển thị").select_option("ORDERS")
    expect(admin.get_by_test_id("alerts")).to_contain_text(link1)

    # 2. Đối tác trả 500 khi gửi → đơn cần kiểm tra → admin hoàn tiền (bắt buộc lý do).
    stack.control(add_status=500)
    link2 = f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}"
    place_order(customer, stack.base_url, link2, "2000")  # 100đ
    assert balance_text(customer, stack.base_url) == "99.870đ"

    admin_go(admin, "Đơn cần kiểm tra")
    row2 = admin.locator("[data-testid^=admin-order-]", has_text=link2)
    until(lambda: row2.count() == 1, "đơn 2 cần kiểm tra", page=admin)
    expect(row2).to_contain_text("Không rõ kết quả")
    row2.get_by_role("button", name="Hoàn tiền").click()
    dialog = admin.get_by_role("dialog")
    expect(dialog.get_by_role("button", name="Hoàn tiền")).to_be_disabled()
    dialog.get_by_label("Lý do").fill("Đã kiểm tra trên đối tác: không có đơn")
    dialog.get_by_role("button", name="Hoàn tiền").click()
    expect(dialog).to_be_hidden()
    assert balance_text(customer, stack.base_url) == "99.970đ"

    # 3. Đơn thứ ba cũng lỗi 500, nhưng đối tác thực ra ĐÃ tạo đơn 555001 → admin gắn mã.
    link3 = f"https://www.tiktok.com/@e2e/video/{secrets.token_hex(4)}"
    place_order(customer, stack.base_url, link3, "1000")
    admin_go(admin, "Đơn cần kiểm tra")
    row3 = admin.locator("[data-testid^=admin-order-]", has_text=link3)
    until(lambda: row3.count() == 1, "đơn 3 cần kiểm tra", page=admin)
    stack.control(add_status=None, statuses={"555001": {"status": "In progress", "remains": "1000"}})
    row3.get_by_role("button", name="Gắn mã đối tác").click()
    dialog = admin.get_by_role("dialog")
    dialog.get_by_label("Mã đơn trên đối tác").fill("555001")
    dialog.get_by_label("Lý do").fill("Thấy đơn 555001 trên trang đối tác")
    dialog.get_by_role("button", name="Gắn mã").click()
    expect(dialog).to_be_hidden()

    admin_go(admin, "Đơn hàng")
    row3_all = admin.locator("[data-testid^=admin-order-]", has_text=link3)
    expect(row3_all).to_contain_text("Đang chạy")
    expect(row3_all).to_contain_text("555001")
    assert balance_text(customer, stack.base_url) == "99.920đ"

    admin_ctx.close()
    customer_ctx.close()
