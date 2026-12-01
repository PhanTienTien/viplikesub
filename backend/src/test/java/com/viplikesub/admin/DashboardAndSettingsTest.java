package com.viplikesub.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.audit.AuditLogRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderService;
import com.viplikesub.settings.SiteSettingsService;
import com.viplikesub.settings.SiteSettingsService.AdminSettings;

class DashboardAndSettingsTest extends OrderIntegrationTest {

	@Autowired
	DashboardService dashboard;

	@Autowired
	SiteSettingsService site;

	@Autowired
	AuditLogRepository audit;

	private AdminSettings original;

	@AfterEach
	void restoreSettings() throws Exception {
		if (original != null) {
			site.update(adminId(), original);
			original = null;
		}
	}

	@Test
	void vnDayBoundaries() {
		// 16:59:59 UTC = 23:59:59 giờ VN; 17:00 UTC = 0 giờ hôm sau giờ VN.
		assertThat(DashboardService.vnDate(LocalDateTime.of(2026, 11, 30, 16, 59, 59))).isEqualTo(LocalDate.of(2026, 11, 30));
		assertThat(DashboardService.vnDate(LocalDateTime.of(2026, 11, 30, 17, 0))).isEqualTo(LocalDate.of(2026, 12, 1));
		assertThat(DashboardService.startOfVnDay(LocalDate.of(2026, 12, 1))).isEqualTo(LocalDateTime.of(2026, 11, 30, 17, 0));
	}

	@Test
	void revenueIsOrdersMinusRefundsIncludingPartial() throws Exception {
		var before = dashboard.summary(14);
		Ready r = ready("100000");
		Order full = place(r, link(), 1000); // 50đ
		Order partial = place(r, link(), 2000); // 100đ
		submitWorker.runOnce();
		FAKE.status(submission(partial).getPartnerOrderId(), "Partial", 500); // hoàn 25đ
		FAKE.status(submission(full).getPartnerOrderId(), "Completed", 0);
		syncWorker.runOnce();

		var after = dashboard.summary(14);
		assertThat(after.revenueToday().subtract(before.revenueToday())).isEqualByComparingTo("125.00");
		assertThat(after.revenue7d().subtract(before.revenue7d())).isEqualByComparingTo("125.00");
		assertThat(after.ordersToday() - before.ordersToday()).isEqualTo(2);
		assertThat(after.days()).hasSize(14);
		assertThat(after.days().getLast().date()).isEqualTo(DashboardService.vnDate(LocalDateTime.now(java.time.ZoneOffset.UTC)));
		assertThat(after.partnerBalance()).isEqualTo("1500000.50");

		mvc.perform(auth(get("/api/admin/dashboard").param("days", "7"), adminToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.days.length()").value(7));
		mvc.perform(auth(get("/api/admin/dashboard"), r.customer().token())).andExpect(status().isForbidden());
	}

	@Test
	void settingsValidationAuditAndPublicSite() throws Exception {
		original = site.get();
		Long admin = adminId();
		AdminSettings bad = new AdminSettings("", "abc", "z", "not-email", "ftp://x", d("-1"), d("10"), 2, d("0"),
				d("-5"), d("501"), d("0"), 501);
		assertThatThrownBy(() -> site.update(admin, bad)).isInstanceOfSatisfying(ApiException.class, e -> assertThat(
				e.getFields()).containsKeys("siteName", "contactPhone", "contactEmail", "supportUrl", "balanceWarnThreshold",
						"balanceMaxAgeMinutes", "topupMin", "topupMax", "defaultMarginPercent", "favoriteAmountPerSlot",
						"favoriteFreeSlots"));
		assertThatThrownBy(() -> site.update(admin, withThresholds(original, "1000", "2000")))
				.isInstanceOfSatisfying(ApiException.class,
						e -> assertThat(e.getFields()).containsKey("balanceStopThreshold"));

		AdminSettings ok = new AdminSettings("Like Nhanh", "0901 234 567", "0901234567", "hotro@likenhanh.vn",
				"https://zalo.me/0901234567", d("300000"), d("30000"), 45, d("20000"), d("10000000"), d("40"), d("100000"), 1);
		site.update(admin, ok);
		assertThat(site.get().siteName()).isEqualTo("Like Nhanh");
		assertThat(site.favoriteRule().amountPerSlot()).isEqualByComparingTo("100000");
		assertThat(site.favoriteRule().freeSlots()).isEqualTo(1);
		assertThat(audit.findByTargetTypeAndTargetIdOrderByIdAsc("settings", "site")).isNotEmpty();

		String pub = body(mvc.perform(get("/api/site")).andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Like Nhanh"))
				.andExpect(jsonPath("$.email").value("hotro@likenhanh.vn")).andReturn());
		assertThat(pub).doesNotContain("300000").doesNotContain("bank").doesNotContain("threshold");

		mvc.perform(json(auth(put("/api/admin/settings"), adminToken()), "{\"siteName\":\"x\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void newThresholdAppliesImmediatelyToOrdersAndTopups() throws Exception {
		original = site.get();
		Ready r = ready("100000");
		site.update(adminId(), withThresholds(original, "2000000", "1600000")); // > số dư giả 1.500.000,50
		assertThatThrownBy(() -> place(r, link(), 1000)).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		site.update(adminId(), original);
		assertThat(place(r, link(), 1000).getTotal()).isEqualByComparingTo(OrderService.total(d("0.05"), 1000));
	}

	@Test
	void defaultMarginFromSettingsIsUsedForImport() throws Exception {
		original = site.get();
		AdminSettings s = original;
		site.update(adminId(), new AdminSettings(s.siteName(), s.contactPhone(), s.contactZalo(), s.contactEmail(),
				s.supportUrl(), s.balanceWarnThreshold(), s.balanceStopThreshold(), s.balanceMaxAgeMinutes(), s.topupMin(),
				s.topupMax(), d("100"), s.favoriteAmountPerSlot(), s.favoriteFreeSlots()));
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		var res = importer.importServices(adminId(), java.util.List.of(String.valueOf(b + 1)), category().getId(), null,
				false);
		assertThat(res.imported().getFirst().unitPrice()).isEqualTo("0.07"); // 0,035 × 2
	}

	private static AdminSettings withThresholds(AdminSettings s, String warn, String stop) {
		return new AdminSettings(s.siteName(), s.contactPhone(), s.contactZalo(), s.contactEmail(), s.supportUrl(),
				new BigDecimal(warn), new BigDecimal(stop), s.balanceMaxAgeMinutes(), s.topupMin(), s.topupMax(),
				s.defaultMarginPercent(), s.favoriteAmountPerSlot(), s.favoriteFreeSlots());
	}
}
