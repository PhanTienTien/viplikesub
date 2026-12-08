package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.catalog.PackageAdminService;
import com.viplikesub.common.ApiException;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.user.Tier;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

/** Đặt đơn: trừ ví đúng, làm tròn đúng, và đơn bị từ chối thì KHÔNG trừ tiền, KHÔNG gọi mạng. */
class OrderPlacementTest extends OrderIntegrationTest {

	@Autowired
	SettingsService settings;

	@Autowired
	UserRepository users;

	private void assertRejectedWithoutCharge(Ready r, Runnable place, HttpStatus status, String fieldOrCode) {
		BigDecimal before = balance(r.customer());
		long ordersBefore = orders.count();
		FAKE.reset();
		assertThatThrownBy(place::run).isInstanceOfSatisfying(ApiException.class, e -> {
			assertThat(e.getStatus()).isEqualTo(status);
			if (status == HttpStatus.BAD_REQUEST) {
				assertThat(e.getFields().keySet().stream().findFirst().orElse(e.getCode())).isEqualTo(fieldOrCode);
			} else {
				assertThat(e.getCode()).isEqualTo(fieldOrCode);
			}
		});
		assertThat(balance(r.customer())).isEqualByComparingTo(before);
		assertThat(orders.count()).isEqualTo(ordersBefore);
		assertThat(FAKE.requests()).isEmpty();
	}

	@Test
	void placingDebitsWalletAndQueuesSubmissionWithoutNetwork() throws Exception {
		Ready r = ready("100000");
		FAKE.reset();
		Order o = orderService.place(r.customer().id(), r.pkg().getId(), link(), 1000L, "ghi chú riêng", null);
		assertThat(o.getStatus()).isEqualTo(OrderStatus.QUEUED);
		assertThat(o.getTotal()).isEqualByComparingTo("50.00"); // 0,05 × 1000
		assertThat(o.getNote()).isEqualTo("ghi chú riêng");
		assertThat(balance(r.customer())).isEqualByComparingTo("99950.00");
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.QUEUED);
		assertThat(ledger.sumByUserId(r.customer().id())).isEqualByComparingTo(balance(r.customer()));
		assertThat(FAKE.requests()).isEmpty(); // chỉ worker mới gọi đối tác
	}

	@Test
	void totalRoundsUpToOneHundredthAndUsesTierPrice() throws Exception {
		Ready r = ready("100000");
		packageAdmin.update(adminId(), r.pkg().getId(), new PackageAdminService.PackageUpdate(r.pkg().getName(),
				d("0.0525"), 100, 100000, 0, Map.of(Tier.AGENT, d("0.04"))));
		assertThat(OrderService.total(d("0.0525"), 333)).isEqualByComparingTo("17.49"); // 17,4825 → 17,49
		assertThat(OrderService.total(d("0.05"), 333)).isEqualByComparingTo("16.65");
		assertThat(orderService.quote(r.customer().id(), r.pkg().getId(), 333L, null).total()).isEqualByComparingTo("17.49");

		User u = users.findById(r.customer().id()).orElseThrow();
		u.setTier(Tier.AGENT);
		users.save(u);
		Order o = place(r, link(), 333);
		assertThat(o.getUnitPrice()).isEqualByComparingTo("0.04");
		assertThat(o.getTotal()).isEqualByComparingTo("13.32");
	}

	@Test
	void youtubeShortLinkIsStoredAndSentAsWatchLink() throws Exception {
		Ready r = ready("100000");
		String id = "yt" + String.format("%09d", System.nanoTime() % 1_000_000_000L);
		Order o = orderService.place(r.customer().id(), r.pkg().getId(), "  https://youtu.be/" + id + "?si=Ab12Cd&t=42 ",
				1000L, null, null);
		String watch = "https://www.youtube.com/watch?v=" + id;
		assertThat(orders.findById(o.getId()).orElseThrow().getLink()).isEqualTo(watch);
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(watch)).hasSize(1);
		// Link khác giữ nguyên.
		String fb = "https://www.facebook.com/share/v/19ZbVvZUXq/";
		assertThat(orderService.place(r.customer().id(), r.pkg().getId(), fb, 1000L, null, null).getLink()).isEqualTo(fb);
	}

	@Test
	void insufficientFundsDebitsNothing() throws Exception {
		Ready r = ready("49.99");
		BigDecimal before = balance(r.customer());
		assertThatThrownBy(() -> place(r, link(), 1000)).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getCode()).isEqualTo("insufficient_balance"));
		assertThat(balance(r.customer())).isEqualByComparingTo(before);
		assertThat(orders.findAll().stream().filter(o -> o.getUserId().equals(r.customer().id()))).isEmpty();
	}

	@Test
	void invalidInputIsRejectedBeforeDebit() throws Exception {
		Ready r = ready("100000");
		Long id = r.customer().id();
		Long pkg = r.pkg().getId();
		assertRejectedWithoutCharge(r, () -> orderService.place(id, pkg, link(), 99L, null, null), HttpStatus.BAD_REQUEST, "quantity");
		assertRejectedWithoutCharge(r, () -> orderService.place(id, pkg, link(), 100001L, null, null), HttpStatus.BAD_REQUEST, "quantity");
		assertRejectedWithoutCharge(r, () -> orderService.place(id, pkg, link(), null, null, null), HttpStatus.BAD_REQUEST, "quantity");
		for (String bad : new String[] { "", "facebook.com/x", "ftp://a.b/c", "https://a b.com", "javascript:alert(1)",
				"https:///nohost", "https://x.com/" + "a".repeat(500) }) {
			assertRejectedWithoutCharge(r, () -> orderService.place(id, pkg, bad, 1000L, null, null), HttpStatus.BAD_REQUEST, "link");
		}
		assertRejectedWithoutCharge(r, () -> orderService.place(id, 999_999L, link(), 1000L, null, null), HttpStatus.BAD_REQUEST, "packageId");
		assertRejectedWithoutCharge(r, () -> orderService.place(id, pkg, link(), 1000L, "x".repeat(501), null), HttpStatus.BAD_REQUEST, "note");
		// Biên hợp lệ.
		assertThat(orderService.place(id, pkg, "HTTPS://m.facebook.com/a?b=c", 100L, null, null).getQuantity()).isEqualTo(100);
		assertThat(orderService.place(id, pkg, "http://fb.com/x", 100000L, null, null).getQuantity()).isEqualTo(100000);
	}

	@Test
	void hiddenPackageOrCustomCommentsWithoutCommentsCannotBeOrdered() throws Exception {
		Ready r = ready("100000");
		packageAdmin.hide(adminId(), r.pkg().getId());
		assertRejectedWithoutCharge(r, () -> place(r, link(), 1000), HttpStatus.BAD_REQUEST, "packageId");

		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Custom Comments", "2500", 10, 100, false)));
		var cc = importOne(b + 1, "30");
		packageAdmin.activate(adminId(), cc.getId());
		partnerStatus.check();
		// Custom Comments mở từ CP4: thiếu danh sách bình luận → 400, không trừ tiền.
		assertRejectedWithoutCharge(r, () -> orderService.place(r.customer().id(), cc.getId(), link(), 10L, null, null),
				HttpStatus.BAD_REQUEST, "comments");
	}

	@Test
	void partnerSideProblemsGiveMaintenanceWithoutDebit() throws Exception {
		Ready r = ready("100000");

		// Chưa đo / lần đo cũ hơn 30 phút.
		settings.set("partner.balance_at",
				LocalDateTime.now(ZoneOffset.UTC).minusMinutes(31).atOffset(ZoneOffset.UTC).toString());
		assertRejectedWithoutCharge(r, () -> place(r, link(), 1000), HttpStatus.SERVICE_UNAVAILABLE, "maintenance");
		settings.set("partner.balance_at", "");
		assertRejectedWithoutCharge(r, () -> place(r, link(), 1000), HttpStatus.SERVICE_UNAVAILABLE, "maintenance");

		// Dưới ngưỡng dừng (20.000đ).
		FAKE.respond("balance", com.viplikesub.FakeSmm17.Response.json("{\"balance\":\"19999.99\",\"currency\":\"VND\"}"));
		partnerStatus.check();
		assertRejectedWithoutCharge(r, () -> place(r, link(), 1000), HttpStatus.SERVICE_UNAVAILABLE, "maintenance");

		// Đúng ngưỡng → nhận.
		FAKE.respond("balance", com.viplikesub.FakeSmm17.Response.json("{\"balance\":\"20000\",\"currency\":\"VND\"}"));
		partnerStatus.check();
		assertThat(place(r, link(), 1000).getStatus()).isEqualTo(OrderStatus.QUEUED);
	}

	@Test
	void lowBalanceAlertsOncePerCrossing() throws Exception {
		ready("0");
		var alertsRepo = context.getBean(com.viplikesub.alert.AlertRepository.class);
		long low = alertsRepo.findByCodeOrderByIdAsc("partner_balance_low").size();
		FAKE.respond("balance", com.viplikesub.FakeSmm17.Response.json("{\"balance\":\"150000\"}"));
		partnerStatus.check();
		partnerStatus.check();
		assertThat(alertsRepo.findByCodeOrderByIdAsc("partner_balance_low")).hasSize((int) low + 1);
		FAKE.reset();
		partnerStatus.check(); // lên lại trên ngưỡng
		FAKE.respond("balance", com.viplikesub.FakeSmm17.Response.json("{\"balance\":\"150000\"}"));
		partnerStatus.check();
		assertThat(alertsRepo.findByCodeOrderByIdAsc("partner_balance_low")).hasSize((int) low + 2);
		FAKE.reset();
		partnerStatus.check();
	}
}
