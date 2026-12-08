"""Đối tác tính bằng USD: tự lấy tỷ giá, giá vốn / giá bán quy ra VNĐ, nhập tay tỷ giá."""

from playwright.sync_api import Browser, expect

from test_cp1_wallet import login
from test_cp2_catalog import admin_go, reload_catalog, svc


def test_usd_partner(browser: Browser, stack) -> None:
    stack.control(reset=True, currency="USD", balance="50", services=[svc(9664, "View Facebook", "Default", "0.030468", 100, 100000, False)])
    stack.sql("update settings set setting_value='USD' where setting_key='partner.currency'")
    stack.sql("delete from settings where setting_key like 'fx.%'")
    page = browser.new_context().new_page()
    try:
        login(page, stack.base_url, stack.admin_username, stack.admin_password)
        admin_go(page, "Dịch vụ smm17")
        expect(page.get_by_text("Chưa có tỷ giá USD")).to_be_visible()

        admin_go(page, "Đối tác")
        page.get_by_role("button", name="Kiểm tra kết nối").click()
        expect(page.get_by_test_id("partner-balance")).to_contain_text("50 USD")
        page.get_by_role("button", name="Cập nhật ngay").click()
        expect(page.get_by_test_id("fx-rate")).to_have_text("26.370đ")

        reload_catalog(page)
        row = page.get_by_test_id("service-row-9664")
        expect(row).to_contain_text("0,030468 USD")
        expect(row.get_by_test_id("sell-price-9664")).to_have_attribute("placeholder", "1.060")

        admin_go(page, "Đối tác")
        page.get_by_text("Nhập tay tỷ giá Vietcombank", exact=True).click()
        page.get_by_label("1 USD bằng bao nhiêu đồng").fill("26.520")
        page.get_by_label("Lý do đổi tỷ giá").fill("theo đối tác")
        expect(page.get_by_role("button", name="Lưu tỷ giá")).to_be_disabled()
        page.get_by_label("Tôi xác nhận tỷ giá này đúng").check()
        page.get_by_role("button", name="Lưu tỷ giá").click()
        expect(page.get_by_test_id("fx-rate")).to_have_text("26.520đ")
    finally:
        stack.sql("update settings set setting_value='VND' where setting_key='partner.currency'")
        stack.control(reset=True)
        page.context.close()
