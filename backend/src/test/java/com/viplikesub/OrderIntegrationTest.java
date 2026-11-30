package com.viplikesub;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRefundRepository;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderService;
import com.viplikesub.order.StatusSyncWorker;
import com.viplikesub.order.Submission;
import com.viplikesub.order.SubmissionRepository;
import com.viplikesub.order.SubmitWorker;
import com.viplikesub.partner.PartnerStatusService;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletService;
import com.viplikesub.wallet.WalletTransactionRepository;

/**
 * Dựng sẵn: gói đang bán (rate 35 → 0,05đ / đơn vị), số dư đối tác vừa đo, khách có tiền. Mỗi đơn dùng link riêng để đếm
 * request `add` của đúng đơn đó (DB dùng chung giữa các test).
 */
public abstract class OrderIntegrationTest extends CatalogIntegrationTest {

	private static final AtomicInteger LINKS = new AtomicInteger();

	@Autowired
	protected OrderService orderService;

	@Autowired
	protected SubmitWorker submitWorker;

	@Autowired
	protected StatusSyncWorker syncWorker;

	@Autowired
	protected OrderRepository orders;

	@Autowired
	protected SubmissionRepository submissions;

	@Autowired
	protected OrderRefundRepository refunds;

	@Autowired
	protected WalletService wallet;

	@Autowired
	protected WalletTransactionRepository ledger;

	@Autowired
	protected PartnerStatusService partnerStatus;

	@Autowired
	protected JdbcTemplate jdbc;

	protected record Ready(Account customer, ServicePackage pkg) {
	}

	protected static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	protected static String link() {
		return "https://www.facebook.com/post/" + LINKS.incrementAndGet() + "-" + System.nanoTime();
	}

	protected Ready ready(String funds) throws Exception {
		return ready(funds, "Default", "35", 100, 100000, false);
	}

	/** Gói đang bán theo loại / rate / giới hạn / bảo hành tuỳ chọn. */
	protected Ready ready(String funds, String type, String rate, long min, long max, boolean refill) throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, type, rate, min, max, refill)));
		ServicePackage p = importOne(b + 1, "30");
		packageAdmin.activate(adminId(), p.getId());
		partnerStatus.check();
		Account a = register();
		if (new BigDecimal(funds).signum() > 0) {
			wallet.apply(a.id(), TxType.ADMIN_CREDIT, new BigDecimal(funds), "nạp test", null, null, null);
		}
		return new Ready(a, reload(p));
	}

	protected Order place(Ready r, String link, long quantity) {
		return orderService.place(r.customer().id(), r.pkg().getId(), link, quantity, null, null);
	}

	protected Order order(Order o) {
		return orders.findById(o.getId()).orElseThrow();
	}

	protected Submission submission(Order o) {
		return submissions.findByOrderId(o.getId()).orElseThrow();
	}

	protected BigDecimal balance(Account a) {
		return wallet.balance(a.id());
	}

	/** Cho phép lần gửi lại kế tiếp chạy ngay (bỏ qua thời gian chờ). */
	protected void makeRetryDue(Order o) {
		jdbc.update("update partner_submissions set next_attempt_at = ? where order_id = ?",
				java.time.LocalDateTime.of(2000, 1, 1, 0, 0), o.getId());
	}
}
