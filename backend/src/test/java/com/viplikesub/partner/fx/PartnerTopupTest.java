package com.viplikesub.partner.fx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;

/** Tỷ giá giá vốn theo lần nạp smm17 gần nhất (VNĐ đã trả / USD nhận được). */
class PartnerTopupTest extends OrderIntegrationTest {

	private static final String BANK = "26180";

	@Autowired
	PartnerTopupService topups;
	@Autowired
	ExchangeRateService rates;

	@BeforeEach
	void usd() {
		clearTopups();
		testSettings.set(ExchangeRateService.CURRENCY, "USD");
		testSettings.set(ExchangeRateService.RATE, BANK);
		testSettings.set(ExchangeRateService.RATE_AT, Times.iso(Times.now()));
		testSettings.set(ExchangeRateService.LAST_ERROR, "");
		FAKE.respond("balance", Response.json("{\"balance\":\"50\",\"currency\":\"USD\"}"));
	}

	@AfterEach
	void vnd() {
		clearTopups();
		testSettings.set(ExchangeRateService.RATE, "");
		testSettings.set(ExchangeRateService.RATE_AT, "");
		testSettings.set(ExchangeRateService.CURRENCY, "VND");
		FAKE.reset();
		partnerStatus.check();
	}

	private void clearTopups() {
		jdbc.update("delete from partner_topups");
	}

	private PartnerTopupService.Recorded rec(String vnd, String usd) throws Exception {
		return topups.record(adminId(), d(vnd), d(usd), "nạp thử");
	}

	private long count(String sql) {
		return jdbc.queryForObject(sql, Long.class);
	}

	/** Câu báo lỗi của đúng trường bị từ chối. */
	private static String fieldError(Runnable call, String field) {
		try {
			call.run();
		} catch (ApiException e) {
			assertThat(e.getFields()).containsKey(field);
			return e.getFields().get(field);
		}
		throw new AssertionError("Không bị từ chối: " + field);
	}

	private long alertCount(String code) {
		return count("select count(*) from alerts where code = '" + code + "'");
	}

	@Test
	void rateIsVndOverUsdRoundedUp() {
		assertThat(PartnerTopupService.rateOf(d("50000"), d("1.887"))).isEqualByComparingTo("26497.09");
		assertThat(PartnerTopupService.rateOf(d("26500"), d("1"))).isEqualByComparingTo("26500.00");
		assertThat(PartnerTopupService.rateOf(d("100000"), d("3"))).isEqualByComparingTo("33333.34");
	}

	@Test
	void withoutTopupCostUsesBankPlusBuffer() {
		assertThat(rates.costSource()).isEqualTo(ExchangeRateService.CostSource.BANK);
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("26441.8");
		assertThat(rates.toVnd(d("2")).orElseThrow()).isEqualByComparingTo("52360");
		assertThat(rates.view().topupRate()).isNull();
		assertThat(rates.view().deviationPercent()).isNull();
	}

	@Test
	void latestTopupDrivesCostAndBalanceWithoutBuffer() throws Exception {
		rec("50000", "1.887");
		assertThat(rates.costSource()).isEqualTo(ExchangeRateService.CostSource.TOPUP);
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("26497.09");
		assertThat(rates.toVnd(d("1.887")).orElseThrow()).isEqualByComparingTo("50000.00");
		rec("100000", "3.9");
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("25641.03");
		ExchangeRateService.View v = rates.view();
		assertThat(v.costSource()).isEqualTo(ExchangeRateService.CostSource.TOPUP);
		assertThat(v.costRate()).isEqualTo("25641.03");
		assertThat(v.balanceRate()).isEqualTo("25641.03");
		assertThat(v.topupRate()).isEqualTo("25641.03");
		assertThat(v.rate()).isEqualTo(BANK);
		assertThat(v.deviationPercent()).isEqualTo("-2.06");
		assertThat(v.topupAt()).isNotNull();
	}

	@Test
	void topupIgnoredWhenPartnerChargesVnd() throws Exception {
		rec("50000", "1.887");
		testSettings.set(ExchangeRateService.CURRENCY, "VND");
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("1");
		assertThat(rates.costSource()).isNull();
		assertThat(rates.view().topupRate()).isNull();
		assertThatThrownBy(() -> rec("50000", "1.887")).isInstanceOf(ApiException.class).hasMessageContaining("VND");
	}

	@Test
	void unknownCurrencyHasNoCostFactorEvenWithTopup() throws Exception {
		rec("50000", "1.887");
		testSettings.set(ExchangeRateService.CURRENCY, "EUR");
		assertThat(rates.costFactor()).isEmpty();
		assertThat(rates.costSource()).isNull();
		assertThat(rates.usable("EUR")).isFalse();
	}

	@Test
	void staleBankRateNoLongerBlocksOrdersOnceTopupExists() throws Exception {
		testSettings.set(ExchangeRateService.RATE_AT, Times.iso(Times.now().minusDays(8)));
		assertThat(rates.usable("USD")).isFalse();
		rec("50000", "1.887");
		assertThat(rates.stale()).isTrue();
		assertThat(rates.usable("USD")).isTrue();
		assertThat(rates.usable("VND")).isFalse();
		Ready r = ready("10000", "Default", "0.030468", 100, 10000, false);
		assertThat(r.pkg().getUnitPrice()).isEqualByComparingTo("1.05");
		assertThat(partnerStatus.lastBalance().balance()).isEqualByComparingTo("1324854.50");
		assertThat(partnerStatus.acceptsOrders()).isTrue();
		assertThat(place(r, link(), 1000).getTotal()).isEqualByComparingTo("1050");
	}

	@Test
	void higherTopupRateStopsLosingPackageButNeverChangesPriceOrReactivates() throws Exception {
		ServicePackage p = ready("0", "Default", "1", 100, 10000, false).pkg();
		BigDecimal price = p.getUnitPrice();
		assertThat(rec("70000", "2").stoppedPackages()).isPositive();
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(reload(p).getUnitPrice()).isEqualByComparingTo(price);
		rec("50000", "2");
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
	}

	@Test
	void smallTopupRateChangeKeepsProfitablePackageOnSale() throws Exception {
		ServicePackage p = ready("0", "Default", "1", 100, 10000, false).pkg();
		assertThat(rec("50000", "1.887").stoppedPackages()).isZero();
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(reload(p).getUnitPrice()).isEqualByComparingTo(p.getUnitPrice());
	}

	@Test
	void invalidInputIsRejectedAndNothingSaved() throws Exception {
		Long admin = adminId();
		String[][] bad = { { "9999.99", "1" }, { "1000000000.01", "40000" }, { "50000.001", "1.887" },
				{ "50000", "0" }, { "50000", "-1" }, { "50000", "1.8870001" }, { "10000", "10" }, { "1000000", "1" } };
		for (String[] b : bad) {
			assertThatThrownBy(() -> topups.record(admin, d(b[0]), d(b[1]), "x")).as(b[0] + " / " + b[1])
					.isInstanceOf(ApiException.class);
		}
		assertThatThrownBy(() -> topups.record(admin, null, d("1"), "x")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> topups.record(admin, d("50000"), null, "x")).isInstanceOf(ApiException.class);
		assertThat(fieldError(() -> topups.record(admin, d("50000"), d("1.887"), "  "), "note")).contains("ghi chú");
		assertThat(fieldError(() -> topups.record(admin, d("50000"), d("1.887"), null), "note")).contains("ghi chú");
		assertThat(fieldError(() -> topups.record(admin, d("50000"), d("1.887"), "x".repeat(501)), "note"))
				.contains("500");
		assertThat(fieldError(() -> topups.record(admin, d("9999"), d("1"), "x"), "vndAmount")).contains("10.000đ");
		assertThat(fieldError(() -> topups.record(admin, d("10000"), d("10"), "x"), "usdAmount")).contains("15.000");
		assertThat(fieldError(() -> topups.record(admin, d("50000"), d("0"), "x"), "usdAmount")).contains("lớn hơn 0");
		assertThat(count("select count(*) from partner_topups")).isZero();
		assertThat(rates.costSource()).isEqualTo(ExchangeRateService.CostSource.BANK);
	}

	@Test
	void boundaryAmountsAreAccepted() throws Exception {
		Long admin = adminId();
		topups.record(admin, d("10000"), d("0.5"), "x");
		topups.record(admin, d("1000000000"), d("40000"), "x");
		topups.record(admin, d("50000.25"), d("1.887123"), "x".repeat(500));
		assertThat(count("select count(*) from partner_topups")).isEqualTo(3);
	}

	@Test
	void topupIsAuditedWithAmountsAndPreviousRate() throws Exception {
		Long admin = adminId();
		long before = count("select count(*) from audit_log where action = 'PARTNER_TOPUP_RECORDED'");
		topups.record(admin, d("50000"), d("1.887"), "  nạp ngày 07/12 ");
		assertThat(count("select count(*) from audit_log where action = 'PARTNER_TOPUP_RECORDED'")).isEqualTo(before + 1);
		var row = jdbc.queryForMap("select actor_id, reason, payload from audit_log "
				+ "where action = 'PARTNER_TOPUP_RECORDED' order by id desc limit 1");
		assertThat(((Number) row.get("actor_id")).longValue()).isEqualTo(admin);
		assertThat(row.get("reason")).isEqualTo("nạp ngày 07/12");
		assertThat(row.get("payload")).isEqualTo("vnd=50000;usd=1.887;rate=26497.09;before=26441.8");
		assertThat(jdbc.queryForObject("select note from partner_topups", String.class)).isEqualTo("nạp ngày 07/12");
	}

	@Test
	void rateFarFromBankStillSavesButAlerts() throws Exception {
		long before = alertCount("partner_topup_rate_far");
		assertThat(rec("50000", "1.887").deviationPercent()).isEqualByComparingTo("1.21");
		assertThat(alertCount("partner_topup_rate_far")).isEqualTo(before);
		assertThat(rec("50000", "1.75").deviationPercent()).isEqualByComparingTo("9.13");
		assertThat(alertCount("partner_topup_rate_far")).isEqualTo(before + 1);
		assertThat(rec("50000", "2.1").deviationPercent()).isEqualByComparingTo("-9.05");
		assertThat(alertCount("partner_topup_rate_far")).isEqualTo(before + 2);
		assertThat(count("select count(*) from partner_topups")).isEqualTo(3);
	}

	@Test
	void withoutBankRateTopupStillWorksAndHasNoDeviation() throws Exception {
		testSettings.set(ExchangeRateService.RATE, "");
		testSettings.set(ExchangeRateService.RATE_AT, "");
		assertThat(rates.costFactor()).isEmpty();
		assertThat(rates.costSource()).isNull();
		assertThat(rec("50000", "1.887").deviationPercent()).isNull();
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("26497.09");
		assertThat(rates.usable("USD")).isTrue();
	}

	@Test
	void deviationBoundaries() {
		assertThat(ExchangeRateService.deviationPercent(d("21000"), d("20000"))).isEqualByComparingTo("5.00");
		assertThat(ExchangeRateService.tooFarFromBank(d("5.00"))).isFalse();
		assertThat(ExchangeRateService.tooFarFromBank(d("5.01"))).isTrue();
		assertThat(ExchangeRateService.tooFarFromBank(d("-5.00"))).isFalse();
		assertThat(ExchangeRateService.tooFarFromBank(d("-5.01"))).isTrue();
		assertThat(ExchangeRateService.tooFarFromBank(null)).isFalse();
		assertThat(ExchangeRateService.deviationPercent(null, d("20000"))).isNull();
		assertThat(ExchangeRateService.deviationPercent(d("20000"), null)).isNull();
		assertThat(ExchangeRateService.deviationPercent(d("20000"), d("0"))).isNull();
	}

	@Test
	void adminApiRecordsAndListsTopups() throws Exception {
		String url = "/api/admin/partner/topups";
		String admin = adminToken();
		String body = "{\"vndAmount\":50000,\"usdAmount\":1.887,\"note\":\"nạp CP7\"}";
		mvc.perform(auth(json(post(url), body), register().token())).andExpect(status().isForbidden());
		mvc.perform(auth(get(url), register().token())).andExpect(status().isForbidden());
		mvc.perform(auth(json(post(url), "{\"vndAmount\":50000,\"usdAmount\":0,\"note\":\"x\"}"), admin))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.usdAmount").exists());
		mvc.perform(auth(json(post(url), body), admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.topup.rate").value("26497.09"))
				.andExpect(jsonPath("$.topup.vndAmount").value("50000"))
				.andExpect(jsonPath("$.topup.usdAmount").value("1.887"))
				.andExpect(jsonPath("$.topup.createdBy").value(ADMIN_USERNAME))
				.andExpect(jsonPath("$.deviationPercent").value("1.21"))
				.andExpect(jsonPath("$.exchangeRate.costSource").value("TOPUP"))
				.andExpect(jsonPath("$.exchangeRate.costRate").value("26497.09"));
		mvc.perform(auth(get(url), admin)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].note").value("nạp CP7"))
				.andExpect(jsonPath("$.items[0].createdBy").value(ADMIN_USERNAME));
		mvc.perform(auth(get("/api/admin/partner/exchange-rate"), admin))
				.andExpect(jsonPath("$.costSource").value("TOPUP")).andExpect(jsonPath("$.rate").value(BANK))
				.andExpect(jsonPath("$.topupRate").value("26497.09"));
	}

	@Test
	void topupsCannotBeEditedOrDeletedThroughApi() throws Exception {
		rec("50000", "1.887");
		Long id = jdbc.queryForObject("select id from partner_topups", Long.class);
		String admin = adminToken();
		String url = "/api/admin/partner/topups/" + id;
		mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(url), admin))
				.andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
		mvc.perform(auth(json(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url), "{}"), admin))
				.andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
		assertThat(count("select count(*) from partner_topups")).isEqualTo(1);
	}
}
