"""CP1: khách đăng ký, tạo yêu cầu nạp; admin cấu hình ngân hàng, duyệt nạp, khoá tài khoản."""

import re
import secrets

from playwright.sync_api import Browser, Page, expect


def login(page: Page, base_url: str, identifier: str, password: str) -> None:
    page.goto(f"{base_url}/dang-nhap")
    page.get_by_label("Tên đăng nhập hoặc email").fill(identifier)
    page.get_by_label("Mật khẩu").fill(password)
    page.get_by_role("button", name="Đăng nhập").click()


def register(page: Page, base_url: str) -> tuple[str, str]:
    username = f"khach_{secrets.token_hex(3)}"
    password = "khach-password-1"
    page.goto(f"{base_url}/dang-ky")
    page.get_by_label("Tên đăng nhập").fill(username)
    page.get_by_label("Email").fill(f"{username}@e2e.local")
    page.get_by_label("Mật khẩu", exact=True).fill(password)
    page.get_by_label("Nhập lại mật khẩu").fill(password)
    page.get_by_role("button", name="Đăng ký").click()
    expect(page).to_have_url(re.compile(r"/dich-vu$"))
    page.get_by_role("link", name="Ví").click()
    expect(page).to_have_url(re.compile(r"/vi$"))
    return username, password


def test_topup_approval_and_lock(browser: Browser, stack) -> None:
    admin_ctx = browser.new_context()
    customer_ctx = browser.new_context()
    admin = admin_ctx.new_page()
    customer = customer_ctx.new_page()

    # Admin đăng nhập, cấu hình tài khoản nhận tiền.
    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin/tong-quan$"))
    admin.get_by_role("link", name="Ngân hàng").click()
    admin.get_by_label("Ngân hàng").fill("Vietcombank")
    admin.get_by_label("Số tài khoản").fill("0123456789")
    admin.get_by_label("Chủ tài khoản").fill("NGUYEN VAN A")
    admin.get_by_role("button", name="Lưu").click()
    expect(admin.get_by_text("Đã lưu")).to_be_visible()

    # Khách đăng ký, ví trống, tạo yêu cầu nạp.
    username, password = register(customer, stack.base_url)
    expect(customer.get_by_test_id("balance")).to_have_text("0đ")

    customer.get_by_label("Tên tài khoản chuyển tiền").fill("NGUYEN VAN KHACH")
    customer.get_by_label("Số tiền (đ)").fill("9000")
    customer.get_by_role("button", name="Tạo yêu cầu nạp").click()
    expect(customer.get_by_text("Số tiền nạp phải từ 10.000đ đến 50.000.000đ")).to_be_visible()

    customer.get_by_label("Số tiền (đ)").fill("150.000")
    customer.get_by_role("button", name="Tạo yêu cầu nạp").click()
    code_el = customer.get_by_test_id("topup-code")
    expect(code_el).to_have_text(re.compile(r"^NAP[A-Z2-7]{6}$"))
    code = code_el.inner_text()
    expect(customer.get_by_text("0123456789")).to_be_visible()
    expect(customer.get_by_test_id("my-topups").get_by_text("Chờ duyệt")).to_be_visible()

    # Admin duyệt đúng mã nạp.
    admin.get_by_role("link", name="Nạp tiền").click()
    row = admin.get_by_test_id(f"topup-row-{code}")
    expect(row).to_be_visible()
    row.get_by_role("button", name="Duyệt").click()
    dialog = admin.get_by_role("dialog")
    expect(dialog).to_contain_text("150.000đ")
    dialog.get_by_role("button", name="Duyệt và cộng tiền").click()
    expect(dialog).to_be_hidden()
    expect(row).to_be_hidden()  # bộ lọc mặc định "Chờ duyệt"

    # Khách thấy số dư và lịch sử.
    customer.reload()
    expect(customer.get_by_test_id("balance")).to_have_text("150.000đ")
    expect(customer.get_by_test_id("my-topups").get_by_text("Đã duyệt")).to_be_visible()
    customer.get_by_role("link", name="Dòng tiền", exact=True).locator("visible=true").first.click()
    expect(customer.get_by_test_id("cashflow")).to_contain_text(f"Nạp tiền {code}")
    expect(customer.get_by_test_id("cashflow")).to_contain_text("+150.000đ")

    # Admin khoá khách: bắt buộc lý do.
    admin.get_by_role("link", name="Người dùng").click()
    user_row = admin.get_by_test_id(f"user-row-{username}")
    expect(user_row).to_contain_text("150.000đ")
    user_row.get_by_role("button", name="Khoá").click()
    dialog = admin.get_by_role("dialog")
    confirm = dialog.get_by_role("button", name="Khoá tài khoản")
    expect(confirm).to_be_disabled()
    dialog.get_by_label("Lý do").fill("Kiểm thử E2E")
    confirm.click()
    expect(user_row).to_contain_text("Đã khoá")

    # Khách bị đăng xuất ở request kế tiếp và không đăng nhập lại được.
    customer.reload()
    expect(customer).to_have_url(re.compile(r"/dang-nhap$"))
    login(customer, stack.base_url, username, password)
    expect(customer.get_by_role("alert")).to_have_text("Tài khoản đã bị khoá")

    admin_ctx.close()
    customer_ctx.close()


def test_customer_cannot_open_admin(browser: Browser, stack) -> None:
    ctx = browser.new_context()
    page = ctx.new_page()
    register(page, stack.base_url)
    page.goto(f"{stack.base_url}/admin/nguoi-dung")
    expect(page).to_have_url(re.compile(r"/dich-vu$"))
    expect(page.get_by_role("link", name="Quản trị")).to_have_count(0)
    ctx.close()


FIREFOX_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0"


def test_login_history(browser: Browser, stack) -> None:
    """Đăng ký + đăng nhập thành công được ghi lại; khách xem của mình, admin xem và lọc theo tên.

    Cùng IP + thiết bị trong 4 giờ chỉ ghi 1 dòng, nên lần đăng nhập dùng trình duyệt khác (Firefox) để được ghi.
    """
    reg_ctx, admin_ctx = browser.new_context(), browser.new_context()
    cust_ctx = browser.new_context(user_agent=FIREFOX_UA)
    username, password = register(reg_ctx.new_page(), stack.base_url)

    customer = cust_ctx.new_page()
    login(customer, stack.base_url, username, "sai-mat-khau-1")  # sai mật khẩu: không ghi
    expect(customer.get_by_text("Sai tên đăng nhập hoặc mật khẩu")).to_be_visible()
    login(customer, stack.base_url, username, password)
    expect(customer).to_have_url(re.compile(r"/dich-vu$"))
    customer.goto(f"{stack.base_url}/tai-khoan")
    rows = customer.get_by_test_id("my-logins").locator("tr")
    expect(rows).to_have_count(2)  # 1 lần đăng nhập + 1 lần đăng ký
    expect(rows.first).to_contain_text("Firefox")
    expect(rows.first).not_to_contain_text("Đăng ký")
    expect(rows.first).not_to_contain_text("Truy cập")
    expect(rows.nth(1)).to_contain_text("Đăng ký")

    admin = admin_ctx.new_page()
    login(admin, stack.base_url, stack.admin_username, stack.admin_password)
    expect(admin).to_have_url(re.compile(r"/admin"))
    admin.goto(f"{stack.base_url}/admin/nguoi-dung")
    admin.get_by_test_id(f"user-row-{username}").get_by_role("button", name="Đăng nhập").click()
    expect(admin).to_have_url(re.compile(r"/admin/lich-su-dang-nhap\?q="))
    admin_rows = admin.get_by_test_id("admin-logins").locator("tr")
    expect(admin_rows).to_have_count(2)
    expect(admin_rows.first).to_contain_text(username)
    expect(admin_rows.first).to_contain_text("Firefox")

    for c in (reg_ctx, cust_ctx, admin_ctx):
        c.close()
