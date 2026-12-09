"""Lịch sử đăng nhập: các trường hợp bổ sung cho test_cp1_wallet.test_login_history.

- Khách chỉ thấy lịch sử của chính mình.
- Khách gọi API admin bị chặn 403.
- Tài khoản bị khoá đăng nhập không được ghi.
- Admin lọc theo IP.
- Cùng IP + thiết bị trong 4 giờ không ghi thêm; đổi thiết bị khi đang dùng phiên sẵn có ghi "Truy cập".
"""

import re

from playwright.sync_api import Browser, Page, expect

from test_cp1_wallet import FIREFOX_UA, login, register


def admin_logins(admin: Page, base_url: str, q: str):
    """Mở trang admin Lịch sử đăng nhập, lọc bằng ô tìm kiếm, trả về các dòng của bảng."""
    admin.goto(f"{base_url}/admin/lich-su-dang-nhap")
    admin.get_by_label("Tên đăng nhập hoặc IP").fill(q)
    admin.get_by_role("button", name="Tìm").click()
    expect(admin).to_have_url(re.compile(r"/admin/lich-su-dang-nhap\?q="))
    return admin.get_by_test_id("admin-logins").locator("tr")


def my_login_rows(page: Page, base_url: str):
    page.goto(f"{base_url}/tai-khoan")
    return page.get_by_test_id("my-logins").locator("tr")


def test_customer_sees_only_own_logins(browser: Browser, stack) -> None:
    ctx_a, ctx_b = browser.new_context(), browser.new_context()
    a, b = ctx_a.new_page(), ctx_b.new_page()

    # A chỉ đăng ký (1 dòng). B đăng ký, đăng nhập lại cùng trình duyệt (không ghi), đăng nhập bằng Firefox (ghi),
    # rồi quay lại phiên Chrome cũ (ghi "Truy cập" vì đổi thiết bị so với dòng gần nhất).
    register(a, stack.base_url)
    b_user, b_pass = register(b, stack.base_url)
    for ua in (None, FIREFOX_UA):  # đang đăng nhập thì /dang-nhap chuyển đi, nên mỗi lần dùng context mới
        extra = browser.new_context(user_agent=ua) if ua else browser.new_context()
        p = extra.new_page()
        login(p, stack.base_url, b_user, b_pass)
        expect(p).to_have_url(re.compile(r"/dich-vu$"))
        extra.close()

    # Một request đã xác thực từ phiên Chrome cũ trước khi mở trang tài khoản, để dòng "Truy cập" đã có khi đọc.
    b.goto(f"{stack.base_url}/vi")
    expect(b.get_by_test_id("wallet-tier")).to_be_visible()
    rows_b = my_login_rows(b, stack.base_url)
    expect(rows_b).to_have_count(3)
    expect(rows_b.nth(0)).to_contain_text("Truy cập")
    expect(rows_b.nth(1)).to_contain_text("Firefox")
    expect(rows_b.nth(2)).to_contain_text("Đăng ký")

    rows_a = my_login_rows(a, stack.base_url)
    expect(rows_a).to_have_count(1)
    expect(rows_a.first).to_contain_text("Đăng ký")

    # API cũng chỉ trả về lịch sử của chính khách, dù có nhiều tài khoản khác trong DB.
    total = a.evaluate(
        """async () => {
            const s = JSON.parse(localStorage.getItem('vls.session'));
            const r = await fetch('/api/me/logins', { headers: { Authorization: 'Bearer ' + s.token } });
            return (await r.json()).total;
        }"""
    )
    assert total == 1

    ctx_a.close()
    ctx_b.close()


def test_customer_cannot_call_admin_logins_api(browser: Browser, stack) -> None:
    ctx = browser.new_context()
    page = ctx.new_page()
    register(page, stack.base_url)

    status = page.evaluate(
        """async () => {
            const s = JSON.parse(localStorage.getItem('vls.session'));
            const r = await fetch('/api/admin/logins', { headers: { Authorization: 'Bearer ' + s.token } });
            return r.status;
        }"""
    )
    assert status == 403

    # Vào thẳng trang admin bằng giao diện cũng bị đưa về trang khách.
    page.goto(f"{stack.base_url}/admin/lich-su-dang-nhap")
    expect(page).to_have_url(re.compile(r"/dich-vu$"))
    ctx.close()


def test_locked_account_login_not_recorded(browser: Browser, stack) -> None:
    cust_ctx, admin_ctx = browser.new_context(), browser.new_context()
    customer, admin = cust_ctx.new_page(), admin_ctx.new_page()
    username, password = register(customer, stack.base_url)

    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin"))
    expect(admin_logins(admin, stack.base_url, username)).to_have_count(1)  # chỉ lần đăng ký

    # Admin khoá khách.
    admin.goto(f"{stack.base_url}/admin/nguoi-dung")
    user_row = admin.get_by_test_id(f"user-row-{username}")
    user_row.get_by_role("button", name="Khoá").click()
    dialog = admin.get_by_role("dialog")
    dialog.get_by_label("Lý do").fill("Kiểm thử E2E lịch sử đăng nhập")
    dialog.get_by_role("button", name="Khoá tài khoản").click()
    expect(user_row).to_contain_text("Đã khoá")

    # Khách đăng nhập đúng mật khẩu nhưng bị từ chối vì đã khoá.
    customer_page = browser.new_context().new_page()
    login(customer_page, stack.base_url, username, password)
    expect(customer_page.get_by_role("alert")).to_have_text("Tài khoản đã bị khoá")

    # Không có dòng mới.
    rows = admin_logins(admin, stack.base_url, username)
    expect(rows).to_have_count(1)
    expect(rows.first).to_contain_text("Đăng ký")

    customer_page.context.close()
    cust_ctx.close()
    admin_ctx.close()


def test_admin_filters_by_ip(browser: Browser, stack) -> None:
    cust_ctx, admin_ctx = browser.new_context(), browser.new_context()
    customer, admin = cust_ctx.new_page(), admin_ctx.new_page()
    username, _ = register(customer, stack.base_url)

    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin"))

    # Lấy IP thật mà backend ghi cho lần đăng ký của khách.
    rows = admin_logins(admin, stack.base_url, username)
    expect(rows).to_have_count(1)
    ip = rows.first.locator("td").nth(2).inner_text().strip()
    assert re.fullmatch(r"[0-9a-fA-F:.]+", ip), f"IP không hợp lệ: {ip!r}"

    # Lọc theo IP: mọi dòng đều đúng IP đó. Bảng xếp mới nhất trước, nhưng các tài khoản admin
    # vừa đăng nhập có thể chen vào, nên tìm khách trong trang đầu thay vì giả định ở dòng 1.
    rows = admin_logins(admin, stack.base_url, ip)
    expect(rows.filter(has_text=username)).to_have_count(1)
    for i in range(rows.count()):
        expect(rows.nth(i).locator("td").nth(2)).to_have_text(re.compile("^" + re.escape(ip)))

    # IP không có ai đăng nhập: bảng rỗng.
    admin_logins(admin, stack.base_url, "203.0.113.")
    expect(admin.get_by_text("Chưa có lần đăng nhập nào")).to_be_visible()

    cust_ctx.close()
    admin_ctx.close()
