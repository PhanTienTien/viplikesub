"""Gói yêu thích: 3 gói miễn phí + 1 gói mỗi 50.000đ trong ví, đánh sao, tải lại vẫn còn, lọc, bỏ sao, khách khác không thấy."""

from playwright.sync_api import Browser, expect

from test_cp1_wallet import register
from test_cp3_orders import credit, setup_package


def test_favorite_packages(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx, other_ctx = browser.new_context(), browser.new_context(), browser.new_context()
    admin, customer, other = admin_ctx.new_page(), customer_ctx.new_page(), other_ctx.new_page()
    setup_package(admin, stack, service_id=8701, name="Tim TikTok yêu thích", category="Tim yêu thích")

    username, _ = register(customer, stack.base_url)
    credit(admin, username, "100.000")  # → 3 miễn phí + 2 = 5 gói
    customer.goto(f"{stack.base_url}/dich-vu")
    row = customer.locator("[data-testid^=shop-package-]", has_text="Tim TikTok yêu thích").first
    star = row.get_by_role("button", name="Thêm vào yêu thích Tim TikTok yêu thích")
    expect(star).to_have_attribute("aria-pressed", "false")
    star.click()
    expect(row.get_by_role("button", name="Bỏ yêu thích Tim TikTok yêu thích")).to_have_attribute("aria-pressed", "true")
    expect(customer.get_by_test_id("sidebar-favorites")).to_contain_text("1/5")

    # Tải lại trang: vẫn còn (lưu trên máy chủ).
    customer.reload()
    expect(row.get_by_role("button", name="Bỏ yêu thích Tim TikTok yêu thích")).to_be_visible()

    # Lọc "Yêu thích" từ thanh bên: chỉ còn gói đã đánh sao.
    customer.get_by_test_id("sidebar-favorites").click()
    expect(customer).to_have_url(f"{stack.base_url}/dich-vu?yeu-thich=1")
    expect(customer.locator("[data-testid^=shop-package-]")).to_have_count(1)
    expect(row).to_be_visible()
    expect(customer.get_by_test_id("favorite-quota")).to_contain_text("1/5")
    expect(customer.get_by_test_id("favorite-quota")).to_contain_text("50.000đ")

    # Khách khác (ví trống) không thấy yêu thích của người này, nhưng vẫn có 3 gói miễn phí.
    register(other, stack.base_url)
    other.goto(f"{stack.base_url}/dich-vu?yeu-thich=1")
    expect(other.get_by_text("Chưa có gói yêu thích")).to_be_visible()
    other.goto(f"{stack.base_url}/dich-vu")
    other_row = other.locator("[data-testid^=shop-package-]", has_text="Tim TikTok yêu thích").first
    other_row.get_by_role("button", name="Thêm vào yêu thích Tim TikTok yêu thích").click()
    expect(other_row.get_by_role("button", name="Bỏ yêu thích Tim TikTok yêu thích")).to_have_attribute("aria-pressed", "true")
    expect(other.get_by_test_id("sidebar-favorites")).to_contain_text("1/3")

    # Bỏ sao ngay trong danh sách yêu thích → danh sách trống.
    row.get_by_role("button", name="Bỏ yêu thích Tim TikTok yêu thích").click()
    expect(customer.get_by_text("Chưa có gói yêu thích")).to_be_visible()
    expect(customer.get_by_test_id("sidebar-favorites")).to_contain_text("0/5")

    admin_ctx.close()
    customer_ctx.close()
    other_ctx.close()
