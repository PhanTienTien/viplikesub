"""CP2: kết nối đối tác (giả), tải danh mục, nhập dịch vụ, giá < 1đ, bật bán, tự ngừng bán, tải lỗi không đổi gì."""

import re

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import login


def svc(sid: int, name: str, type_: str, rate: str, min_: int, max_: int, refill: bool) -> dict:
    # Giống đối tác thật: mã là số, các con số là chuỗi.
    return {"service": sid, "name": name, "type": type_, "category": "Facebook Like", "rate": rate,
            "min": str(min_), "max": str(max_), "refill": refill}


CATALOG = [
    svc(7001, "Like Facebook Việt", "Default", "35", 100, 50000, False),
    svc(7002, "Follow Facebook bảo hành", "Default", "1000", 50, 10000, True),
    svc(7003, "Combo Like", "Package", "9000", 1, 1, False),
]


def admin_go(page: Page, name: str) -> None:
    page.get_by_role("navigation", name="Quản trị").get_by_role("link", name=name, exact=True).click()


def reload_catalog(page: Page) -> None:
    admin_go(page, "Dịch vụ smm17")
    page.get_by_role("button", name="Tải lại danh mục").click()


def test_catalog_import_activate_autostop(browser: Browser, stack) -> None:
    stack.control(reset=True, services=CATALOG, balance="2500000")
    ctx = browser.new_context()
    page = ctx.new_page()
    login(page, stack.base_url, stack.admin_username, stack.admin_password)
    expect(page).to_have_url(re.compile(r"/admin/tong-quan$"))

    # Kết nối + số dư.
    admin_go(page, "Đối tác")
    expect(page.get_by_test_id("partner-enabled")).to_have_text("Đang bật")
    page.get_by_role("button", name="Kiểm tra kết nối").click()
    expect(page.get_by_test_id("partner-balance")).to_contain_text("2.500.000đ")

    # Danh mục web.
    admin_go(page, "Danh mục")
    page.get_by_role("button", name="Thêm danh mục").click()
    dialog = page.get_by_role("dialog")
    dialog.get_by_label("Nền tảng").fill("Facebook")
    dialog.get_by_label("Tên danh mục").fill("Like bài viết")
    dialog.get_by_role("button", name="Lưu").click()
    expect(page.get_by_role("cell", name="Like bài viết")).to_be_visible()

    # Tải danh mục đối tác, Package bị khoá.
    reload_catalog(page)
    expect(page.get_by_test_id("refresh-result")).to_contain_text("thành công, 3 dịch vụ")
    expect(page.get_by_label("Chọn dịch vụ 7003")).to_be_disabled()
    # Giá gốc smm17 (rate / 1000 + giá mỗi lượt), giá bán theo % lãi làm gợi ý, % lãi.
    svc_row = page.get_by_test_id("service-row-7001")
    expect(svc_row).to_contain_text("35đ")
    expect(svc_row).to_contain_text("0,035đ / lượt")
    expect(svc_row.get_by_test_id("sell-price-7001")).to_have_attribute("placeholder", "50")
    expect(svc_row).to_contain_text("42,9%")

    # Nhập 2 dịch vụ: 7001 theo % lãi, 7002 sửa tay giá bán 1.500đ / 1000 (gõ giá thì tự tick chọn).
    page.get_by_label("Chọn dịch vụ 7001").check()
    page.get_by_test_id("sell-price-7002").fill("1.500")
    expect(page.get_by_label("Chọn dịch vụ 7002")).to_be_checked()
    expect(page.get_by_test_id("service-row-7002")).to_contain_text("Giá sửa tay")
    page.get_by_label("Vào danh mục web").select_option(label="Facebook · Like bài viết")
    page.get_by_role("button", name="Nhập thành sản phẩm").click()
    expect(page.get_by_test_id("import-result")).to_contain_text("Đã nhập 2, bỏ qua 0")

    # Gói mới ở trạng thái ẩn, giá < 1đ hiển thị đúng; bật bán.
    admin_go(page, "Sản phẩm & gói")
    row = page.get_by_test_id("package-row-7001")
    expect(row).to_contain_text("Đang ẩn")
    expect(row.get_by_test_id("unit-price")).to_contain_text("0,05đ · ≈ 50đ / 1000")
    expect(page.get_by_test_id("package-row-7002").get_by_test_id("unit-price")).to_contain_text("1,50đ")
    row.get_by_role("button", name="Bật bán").click()
    expect(row).to_contain_text("Đang bán")

    # Tải lỗi (HTTP 500): không gói nào đổi.
    stack.control(services_status=500)
    reload_catalog(page)
    expect(page.get_by_test_id("refresh-result")).to_contain_text("thất bại")
    admin_go(page, "Sản phẩm & gói")
    expect(row).to_contain_text("Đang bán")

    # Đối tác gỡ 7001 → tự ngừng bán + cảnh báo.
    stack.control(services_status=None, services=[CATALOG[1], CATALOG[2]])
    reload_catalog(page)
    expect(page.get_by_test_id("refresh-result")).to_contain_text("thành công, 2 dịch vụ")
    admin_go(page, "Sản phẩm & gói")
    expect(row).to_contain_text("Ngừng bán")
    expect(row).to_contain_text("Đối tác gỡ dịch vụ")
    expect(page.get_by_test_id("package-row-7002")).to_contain_text("Đang ẩn")

    admin_go(page, "Cảnh báo")
    expect(page.get_by_test_id("alerts")).to_contain_text("đã tự ngừng bán: Đối tác gỡ dịch vụ")
    expect(page.get_by_test_id("alerts")).to_contain_text("Nghiêm trọng")
    ctx.close()
