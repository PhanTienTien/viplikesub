package com.viplikesub.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.IntegrationTest;
import com.viplikesub.audit.AuditLogRepository;
import com.viplikesub.common.ApiException;

class TopupServiceTest extends IntegrationTest {

	@Autowired
	TopupService topups;

	@Autowired
	WalletService wallet;

	@Autowired
	WalletTransactionRepository transactions;

	@Autowired
	AuditLogRepository auditLogs;

	@Autowired
	com.viplikesub.user.UserRepository users;

	private static final String SENDER = "NGUYEN VAN A";

	private static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	private static void assertField(Runnable r, String field) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(ApiException.class, e -> {
			assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
			assertThat(e.getFields()).containsKey(field);
		});
	}

	@Test
	void senderNameIsRequiredAndBounded() throws Exception {
		Long id = register().id();
		assertField(() -> topups.create(id, d("10000"), null, null, false), "senderName");
		assertField(() -> topups.create(id, d("10000"), "   ", null, false), "senderName");
		assertField(() -> topups.create(id, d("10000"), "x".repeat(101), null, false), "senderName");
		assertField(() -> topups.create(id, d("10000"), SENDER, "b".repeat(101), false), "senderBank");
		// Số tiền sai báo trước, tên trống không che lỗi số tiền.
		assertField(() -> topups.create(id, d("1"), null, null, false), "amount");

		TopupRequest t = topups.create(id, d("10000"), "  " + "x".repeat(100) + " ", "  ", false);
		assertThat(t.getSenderName()).isEqualTo("x".repeat(100));
		assertThat(t.getSenderBank()).isNull();
		TopupRequest t2 = topups.create(id, d("10000"), SENDER, " MB Bank ", false);
		assertThat(t2.getSenderBank()).isEqualTo("MB Bank");
		assertThat(t2.getSenderBank().length()).isLessThanOrEqualTo(TopupService.SENDER_MAX);
		topups.create(id, d("10000"), SENDER, "b".repeat(100), false);
	}

	@Test
	void rememberSavesSenderOnProfileOnlyWhenAsked() throws Exception {
		Long id = register().id();
		topups.create(id, d("10000"), "TEN KHONG LUU", "ACB", false);
		assertThat(users.findById(id).orElseThrow().getTopupSenderName()).isNull();
		assertThat(users.findById(id).orElseThrow().getTopupSenderBank()).isNull();

		topups.create(id, d("10000"), " PHAN VAN B ", "Vietcombank", true);
		assertThat(users.findById(id).orElseThrow().getTopupSenderName()).isEqualTo("PHAN VAN B");
		assertThat(users.findById(id).orElseThrow().getTopupSenderBank()).isEqualTo("Vietcombank");

		// Bỏ tích: giữ nguyên tên đã lưu.
		topups.create(id, d("10000"), "TEN KHAC", null, false);
		assertThat(users.findById(id).orElseThrow().getTopupSenderName()).isEqualTo("PHAN VAN B");
		// Lưu lần mới không có ngân hàng: xoá ngân hàng đã lưu.
		topups.create(id, d("10000"), "PHAN VAN C", "", true);
		assertThat(users.findById(id).orElseThrow().getTopupSenderName()).isEqualTo("PHAN VAN C");
		assertThat(users.findById(id).orElseThrow().getTopupSenderBank()).isNull();
	}

	@Test
	void approvedTotalCountsOnlyApprovedInRange() throws Exception {
		Long id = register().id();
		Long other = register().id();
		Long admin = adminId();
		TopupRequest a = topups.create(id, d("10000"), SENDER, null, false);
		TopupRequest b = topups.create(id, d("25000"), SENDER, null, false);
		TopupRequest c = topups.create(id, d("40000"), SENDER, null, false);
		topups.create(id, d("70000"), SENDER, null, false); // chờ duyệt: không tính
		TopupRequest o = topups.create(other, d("90000"), SENDER, null, false);
		assertThat(topups.approvedTotal(id, null, null)).isEqualByComparingTo("0");
		topups.approve(a.getId(), admin, null);
		topups.approve(b.getId(), admin, null);
		topups.reject(c.getId(), admin, "không thấy tiền");
		topups.approve(o.getId(), admin, null);
		assertThat(topups.approvedTotal(id, null, null)).isEqualByComparingTo("35000");

		java.time.LocalDateTime created = b.getCreatedAt();
		assertThat(topups.approvedTotal(id, created.plusSeconds(1), null)).isEqualByComparingTo("0");
		assertThat(topups.approvedTotal(id, null, created.minusDays(1))).isEqualByComparingTo("0");
		assertThat(topups.approvedTotal(id, created.minusDays(1), created.plusDays(1))).isEqualByComparingTo("35000");
		assertThat(topups.mine(id, created.minusDays(1), created.plusDays(1),
				org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements()).isEqualTo(4);
		assertThat(topups.mine(id, created.plusDays(1), null, org.springframework.data.domain.PageRequest.of(0, 10))
				.getTotalElements()).isZero();
	}

	@Test
	void amountMustBeWholeAndWithinLimits() throws Exception {
		Long id = register().id();
		assertField(() -> topups.create(id, d("9999"), SENDER, null, false), "amount");
		assertField(() -> topups.create(id, d("50000001"), SENDER, null, false), "amount");
		assertField(() -> topups.create(id, d("10000.50"), SENDER, null, false), "amount");
		assertField(() -> topups.create(id, null, SENDER, null, false), "amount");
		assertThatThrownBy(() -> topups.create(id, d("1"), SENDER, null, false))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields().get("amount"))
						.isEqualTo("Số tiền nạp phải từ 10.000đ đến 50.000.000đ"));

		assertThat(topups.create(id, d("10000"), SENDER, null, false).getAmount()).isEqualByComparingTo("10000");
		assertThat(topups.create(id, d("50000000"), SENDER, null, false).getAmount()).isEqualByComparingTo("50000000");
		assertThat(topups.create(id, d("10000.00"), SENDER, null, false).getStatus()).isEqualTo(TopupStatus.PENDING);
	}

	@Test
	void codesHaveFormatAndAreUnique() throws Exception {
		Long id = register().id();
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 20; i++) {
			String code = topups.create(id, d("10000"), SENDER, null, false).getCode();
			assertThat(code).matches("^NAP[A-Z2-7]{6}$");
			assertThat(seen.add(code)).isTrue();
		}
	}

	@Test
	void creatingRequestDoesNotTouchWallet() throws Exception {
		Long id = register().id();
		topups.create(id, d("20000"), SENDER, null, false);
		assertThat(wallet.balance(id)).isEqualByComparingTo("0");
		assertThat(transactions.countByUserId(id)).isZero();
	}

	@Test
	void approveCreditsWalletOnceWithLedgerAndAudit() throws Exception {
		Long id = register().id();
		Long admin = adminId();
		TopupRequest t = topups.create(id, d("150000"), SENDER, null, false);

		TopupRequest approved = topups.approve(t.getId(), admin, " đã đối chiếu ");
		assertThat(approved.getStatus()).isEqualTo(TopupStatus.APPROVED);
		assertThat(approved.getReviewedBy()).isEqualTo(admin);
		assertThat(approved.getNote()).isEqualTo("đã đối chiếu");
		assertThat(wallet.balance(id)).isEqualByComparingTo("150000");
		assertThat(transactions.countByTopupId(t.getId())).isEqualTo(1);
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("topup", t.getId().toString()))
				.extracting("action").containsExactly("TOPUP_APPROVE");

		assertThatThrownBy(() -> topups.approve(t.getId(), admin, null))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		assertThat(wallet.balance(id)).isEqualByComparingTo("150000");
		assertThat(transactions.countByTopupId(t.getId())).isEqualTo(1);
	}

	@Test
	void rejectNeedsReasonAndBlocksLaterApproval() throws Exception {
		Long id = register().id();
		Long admin = adminId();
		TopupRequest t = topups.create(id, d("30000"), SENDER, null, false);

		assertField(() -> topups.reject(t.getId(), admin, "  "), "reason");
		TopupRequest rejected = topups.reject(t.getId(), admin, "Không thấy tiền về");
		assertThat(rejected.getStatus()).isEqualTo(TopupStatus.REJECTED);

		assertThatThrownBy(() -> topups.approve(t.getId(), admin, null))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		assertThatThrownBy(() -> topups.reject(t.getId(), admin, "lần 2"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		assertThat(wallet.balance(id)).isEqualByComparingTo("0");
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("topup", t.getId().toString()))
				.extracting("action").containsExactly("TOPUP_REJECT");
	}

	@Test
	void unknownTopupIs404() throws Exception {
		Long admin = adminId();
		assertThatThrownBy(() -> topups.approve(999_999_999L, admin, null))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
	}

	/** Hai admin bấm "Duyệt" cùng lúc (2 thread, 2 transaction thật): chỉ được cộng tiền đúng 1 lần. */
	@Test
	void concurrentApprovalsCreditExactlyOnce() throws Exception {
		Long id = register().id();
		Long admin = adminId();
		TopupRequest t = topups.create(id, d("100000"), SENDER, null, false);

		int threads = 4;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			Callable<Boolean> task = () -> {
				start.await();
				try {
					topups.approve(t.getId(), admin, null);
					return true;
				} catch (ApiException e) {
					assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
					return false;
				}
			};
			results.add(pool.submit(task));
		}
		start.countDown();
		int successes = 0;
		for (Future<Boolean> f : results) {
			if (f.get(30, TimeUnit.SECONDS)) {
				successes++;
			}
		}
		pool.shutdown();

		assertThat(successes).isEqualTo(1);
		assertThat(wallet.balance(id)).isEqualByComparingTo("100000");
		assertThat(transactions.countByTopupId(t.getId())).isEqualTo(1);
	}
}
