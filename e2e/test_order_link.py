"""Ô nhập link khi đặt đơn: hướng dẫn + link mẫu theo nền tảng, youtu.be tự đổi sang youtube.com/watch, nhắc link chia sẻ Facebook."""

import secrets
import string

from playwright.sync_api import Browser, expect

from test_cp1_wallet import register
from test_cp3_orders import credit, partner_id_for, setup_package


def video_id() -> str:
    alphabet = string.ascii_letters + string.digits
    return "".join(secrets.choice(alphabet) for _ in range(11))


def test_order_link_guide_and_youtube_normalize(browser: Browser, stack) -> None:
    admin_ctx, customer_ctx = browser.new_context(), browser.new_context()
    admin, customer = admin_ctx.new_page(), customer_ctx.new_page()
    try:
        setup_package(admin, stack, service_id=8401, name="View TikTok link", category="View link")
        username, _ = register(customer, stack.base_url)
        credit(admin, username, "100.000")

        customer.goto(f"{stack.base_url}/dich-vu")
        pkg = customer.locator("[data-testid^=shop-package-]", has_text="View TikTok link").first
        pkg.get_by_role("button", name="Đặt đơn").click()
        dialog = customer.get_by_role("dialog")
        link = dialog.get_by_label("Link")

        # Danh mục nền tảng TikTok → hướng dẫn và link mẫu TikTok.
        expect(link).to_have_attribute("placeholder", "https://www.tiktok.com/@ten/video/…")
        expect(dialog.get_by_text("Dán link video TikTok")).to_contain_text("VD: https://www.tiktok.com/@ten/video/…")
        expect(dialog.get_by_test_id("link-normalized")).to_have_count(0)

        # Link chia sẻ Facebook: chỉ nhắc, không chặn.
        link.fill("https://www.facebook.com/share/v/19ZbVvZUXq/")
        expect(dialog.get_by_test_id("link-share-warning")).to_be_visible()
        expect(dialog.get_by_role("button", name="Đặt đơn")).to_be_enabled()
        link.fill("https://www.facebook.com/reel/1724060082206398")
        expect(dialog.get_by_test_id("link-share-warning")).to_have_count(0)

        # youtu.be có si và t → thấy trước link sẽ gửi; đơn lưu và gửi đối tác đúng link đó.
        vid = video_id()
        watch = f"https://www.youtube.com/watch?v={vid}"
        link.fill(f"https://youtu.be/{vid}?si=Ab12Cd34&t=42")
        expect(dialog.get_by_test_id("link-normalized")).to_have_text(f"Link sẽ gửi: {watch}")
        dialog.get_by_label("Số lượng").fill("1000")
        expect(dialog.get_by_test_id("quote-total")).not_to_have_text("—")
        dialog.get_by_role("button", name="Đặt đơn").click()
        expect(dialog.get_by_test_id("order-done")).to_be_visible()
        partner_id_for(stack, watch)

        customer.goto(f"{stack.base_url}/don-hang")
        expect(customer.get_by_test_id("orders").locator("tr").first).to_contain_text(watch)
    finally:
        admin_ctx.close()
        customer_ctx.close()
