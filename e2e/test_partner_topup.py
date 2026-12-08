"""Tỷ giá giá vốn theo lần nạp smm17 gần nhất: ghi lần nạp, giá vốn đổi theo, gói lãi mỏng tự ngừng bán, lịch sử."""

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import login
from test_cp2_catalog import admin_go, reload_catalog, svc


def record_topup(page: Page, vnd: str, usd: str, note: str) -> None:
    admin_go(page, "Đối tác")
    page.get_by_label("Số tiền đã trả (đ)").fill(vnd)
    page.get_by_label("Số USD nhận được").fill(usd)
    page.get_by_role("button", name="Ghi lần nạp").click()
    dialog = page.get_by_role("dialog")
    expect(dialog).to_be_visible()
    dialog.get_by_label("Ghi chú").fill(note)
    dialog.get_by_role("button", name="Ghi lần nạp").click()
    expect(dialog).to_be_hidden()


def test_partner_topup_rate(browser: Browser, stack) -> None:
    stack.control(reset=True, currency="USD", balance="1.887",
                  services=[svc(9665, "View Reels", "Default", "0.030468", 100, 100000, False)])
    stack.sql("update settings set setting_value='USD' where setting_key='partner.currency'")
    stack.sql("delete from settings where setting_key like 'fx.%'")
    stack.sql("delete from partner_topups")
    page = browser.new_context().new_page()
    try:
        login(page, stack.base_url, stack.admin_username, stack.admin_password)
        admin_go(page, "Đối tác")
        page.get_by_role("button", name="Kiểm tra kết nối").click()
        page.get_by_role("button", name="Cập nhật ngay").click()
        expect(page.get_by_test_id("fx-rate")).to_have_text("26.370đ")
        expect(page.get_by_test_id("fx-cost-source")).to_contain_text("Vietcombank + 1%")
        expect(page.get_by_text("Chưa ghi lần nạp nào")).to_be_visible()

        # Nhập dịch vụ với giá bán sửa tay 1.000đ / 1000 (1đ / lượt), bật bán.
        admin_go(page, "Danh mục")
        page.get_by_role("button", name="Thêm danh mục").click()
        dialog = page.get_by_role("dialog")
        dialog.get_by_label("Nền tảng").fill("Facebook")
        dialog.get_by_label("Tên danh mục").fill("View Reels nạp")
        dialog.get_by_role("button", name="Lưu").click()
        expect(page.get_by_role("cell", name="View Reels nạp")).to_be_visible()
        reload_catalog(page)
        page.get_by_test_id("sell-price-9665").fill("1.000")
        page.get_by_label("Vào danh mục web").select_option(label="Facebook · View Reels nạp")
        page.get_by_role("button", name="Nhập thành sản phẩm").click()
        expect(page.get_by_test_id("import-result")).to_contain_text("Đã nhập 1")
        admin_go(page, "Sản phẩm & gói")
        row = page.get_by_test_id("package-row-9665")
        row.get_by_role("button", name="Bật bán").click()
        expect(row).to_contain_text("Đang bán")

        # Lần nạp thật ở CP7: 50.000đ → 1,887 USD. Xem trước tỷ giá và % lệch Vietcombank.
        admin_go(page, "Đối tác")
        page.get_by_label("Số tiền đã trả (đ)").fill("50.000")
        page.get_by_label("Số USD nhận được").fill("1,887")
        expect(page.get_by_test_id("topup-preview")).to_contain_text("26.497,09đ")
        expect(page.get_by_test_id("topup-preview")).to_contain_text("+0,48%")
        record_topup(page, "50.000", "1,887", "nạp ngày 07/12")
        expect(page.get_by_test_id("topup-done")).to_contain_text("26.497,09đ")
        expect(page.get_by_test_id("fx-cost-rate")).to_contain_text("26.497,09đ")
        expect(page.get_by_test_id("fx-cost-source")).to_contain_text("theo lần nạp smm17")
        expect(page.get_by_test_id("fx-rate")).to_contain_text("26.370đ")
        expect(page.get_by_test_id("fx-deviation")).to_contain_text("+0,48%")
        history = page.get_by_test_id("partner-topups").locator("tr")
        expect(history).to_have_count(1)
        expect(history.first).to_contain_text("50.000đ")
        expect(history.first).to_contain_text("1,887 USD")
        expect(history.first).to_contain_text("26.497,09đ")
        expect(history.first).to_contain_text("nạp ngày 07/12")
        expect(history.first).to_contain_text(stack.admin_username)

        # Giá bán gợi ý trên trang dịch vụ tính theo tỷ giá lần nạp: 0,030468 × 26.497,09 / 1000 × 1,3 → 1,05đ.
        reload_catalog(page)
        expect(page.get_by_test_id("sell-price-9665")).to_have_attribute("placeholder", "1.050")
        admin_go(page, "Sản phẩm & gói")
        expect(row).to_contain_text("Đang bán")

        # Lần nạp tỷ giá cao (lệch > 5%): cảnh báo trong hộp xác nhận; giá vốn vượt 1đ / lượt → gói tự ngừng bán.
        admin_go(page, "Đối tác")
        page.get_by_label("Số tiền đã trả (đ)").fill("50.000")
        page.get_by_label("Số USD nhận được").fill("1,5")
        page.get_by_role("button", name="Ghi lần nạp").click()
        expect(page.get_by_test_id("topup-far")).to_contain_text("quá 5%")
        dialog = page.get_by_role("dialog")
        dialog.get_by_label("Ghi chú").fill("thử tỷ giá cao")
        dialog.get_by_role("button", name="Ghi lần nạp").click()
        expect(page.get_by_test_id("topup-done")).to_contain_text("1 gói bị ngừng bán")
        expect(history).to_have_count(2)
        expect(history.first).to_contain_text("33.333,34đ")
        admin_go(page, "Sản phẩm & gói")
        expect(row).to_contain_text("Ngừng bán")
        expect(row.get_by_test_id("unit-price")).to_contain_text("1,00đ")
    finally:
        stack.sql("delete from partner_topups")
        stack.sql("update settings set setting_value='VND' where setting_key='partner.currency'")
        stack.control(reset=True)
        page.context.close()
