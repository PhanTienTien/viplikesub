package com.viplikesub.partner.fx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import com.sun.net.httpserver.HttpServer;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.partner.snapshot.CatalogRefreshService;

class ExchangeRateTest extends OrderIntegrationTest {

	private static volatile String xml = "";
	private static volatile int code = 200;
	private static final HttpServer FX = start();

	private static HttpServer start() {
		try {
			HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			s.createContext("/fx", ex -> {
				byte[] b = xml.getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(code, b.length);
				ex.getResponseBody().write(b);
				ex.close();
			});
			s.start();
			return s;
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void fx(DynamicPropertyRegistry r) {
		r.add("partner.fx.base-url", () -> "http://127.0.0.1:" + FX.getAddress().getPort() + "/fx");
	}

	@Autowired
	FxUpdateService fx;
	@Autowired
	ExchangeRateService rates;
	@Autowired
	FxRateClient client;
	@Autowired
	CatalogRefreshService catalogRefresh;
	@Autowired
	TransactionTemplate tx;

	@BeforeEach
	void usd() {
		testSettings.set(ExchangeRateService.CURRENCY, "USD");
		testSettings.set(ExchangeRateService.LAST_ERROR, "");
		clearRate();
		source("26,370.00");
		FAKE.respond("balance", Response.json("{\"balance\":\"50\",\"currency\":\"USD\"}"));
	}

	@AfterEach
	void vnd() {
		clearRate();
		testSettings.set(ExchangeRateService.CURRENCY, "VND");
		FAKE.reset();
		partnerStatus.check();
	}

	private void clearRate() {
		testSettings.set(ExchangeRateService.RATE, "");
		testSettings.set(ExchangeRateService.RATE_AT, "");
	}

	private static void source(String sell) {
		code = 200;
		xml = """
				<ExrateList><Exrate CurrencyCode="AUD" CurrencyName="A" Buy="1" Transfer="2" Sell="17,000.00" />
				<Exrate CurrencyCode="USD" CurrencyName="US DOLLAR" Buy="25,960.00" Transfer="25,990.00" Sell="%s" /></ExrateList>"""
				.formatted(sell);
	}

	private long alertCount(String type) {
		return jdbc.queryForList("select * from alerts").stream().filter(m -> m.containsValue(type)).count();
	}

	@Test
	void automaticUpdateStoresSellRate() {
		assertThat(fx.refresh().rate()).isEqualTo("26370");
		assertThat(rates.costFactor().orElseThrow()).isEqualByComparingTo("26633.7");
		assertThat(rates.toVnd(d("20")).orElseThrow()).isEqualByComparingTo("527400");
		assertThat(rates.view().source()).isEqualTo("Vietcombank");
		assertThat(rates.stale()).isFalse();
	}

	@Test
	void badOrStrangeRateKeepsOldValueAndAlertsOnce() {
		fx.refresh();
		long before = alertCount("fx_update_failed");
		source("30,000.00");
		assertThat(fx.refresh().lastError()).contains("5%");
		assertThat(alertCount("fx_update_failed")).isEqualTo(before + 1);
		fx.refresh();
		assertThat(alertCount("fx_update_failed")).isEqualTo(before + 1);
		source("1.00");
		assertThat(fx.refresh().lastError()).contains("ngoài khoảng");
		xml = "<html>";
		assertThat(fx.refresh().lastError()).contains("Không đọc được");
		code = 500;
		assertThat(fx.refresh().lastError()).contains("500");
		assertThat(rates.stored()).isEqualByComparingTo("26370");
		source("26,400.00");
		assertThat(fx.refresh().lastError()).isNull();
		assertThat(rates.stored()).isEqualByComparingTo("26400");
	}

	@Test
	void boundaries() {
		assertThat(ExchangeRateService.inRange(d("15000"))).isTrue();
		assertThat(ExchangeRateService.inRange(d("14999.99"))).isFalse();
		assertThat(ExchangeRateService.inRange(d("50000"))).isTrue();
		assertThat(ExchangeRateService.inRange(d("50000.01"))).isFalse();
		assertThat(ExchangeRateService.tooFar(d("20000"), d("21000"))).isFalse();
		assertThat(ExchangeRateService.tooFar(d("20000"), d("21000.01"))).isTrue();
		assertThat(ExchangeRateService.tooFar(d("20000"), d("18999.99"))).isTrue();
		assertThat(ExchangeRateService.tooFar(null, d("26000"))).isFalse();
	}

	@Test
	void neverCallsNetworkInsideTransaction() {
		assertThatThrownBy(() -> tx.executeWithoutResult(s -> client.usdSell())).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void withoutRateNothingCanBeImportedOrSold() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b, "Default", "0.030468", 100, 1000, false)));
		assertThatThrownBy(() -> importOne(b, "30")).isInstanceOf(ApiException.class).hasMessageContaining("tỷ giá");
		partnerStatus.check();
		assertThat(partnerStatus.lastBalance()).isNull();
		assertThat(partnerStatus.acceptsOrders()).isFalse();
	}

	@Test
	void usdOrderFlowUsesConvertedPriceAndBalance() throws Exception {
		fx.refresh();
		Ready r = ready("10000", "Default", "0.030468", 100, 10000, false);
		assertThat(r.pkg().getUnitPrice()).isEqualByComparingTo("1.06");
		assertThat(partnerStatus.lastBalance().balance()).isEqualByComparingTo("1318500");
		assertThat(place(r, link(), 1000).getTotal()).isEqualByComparingTo("1060");
		FAKE.respond("balance", Response.json("{\"balance\":\"0.5\",\"currency\":\"USD\"}"));
		partnerStatus.check();
		assertThat(partnerStatus.acceptsOrders()).isFalse();
	}

	@Test
	void currencyMismatchOrStaleRateStopsOrdersBeforeWallet() throws Exception {
		fx.refresh();
		Ready r = ready("10000", "Default", "0.03", 100, 10000, false);
		long before = alertCount("partner_currency_mismatch");
		FAKE.respond("balance", Response.json("{\"balance\":\"999999\",\"currency\":\"VND\"}"));
		partnerStatus.check();
		assertThat(alertCount("partner_currency_mismatch")).isEqualTo(before + 1);
		partnerStatus.check();
		assertThat(alertCount("partner_currency_mismatch")).isEqualTo(before + 1);
		assertThatThrownBy(() -> place(r, link(), 1000)).isInstanceOf(ApiException.class);
		assertThat(balance(r.customer())).isEqualByComparingTo("10000");

		FAKE.respond("balance", Response.json("{\"balance\":\"50\",\"currency\":\"USD\"}"));
		partnerStatus.check();
		assertThat(partnerStatus.acceptsOrders()).isTrue();
		testSettings.set(ExchangeRateService.RATE_AT, Times.iso(Times.now().minusDays(8)));
		assertThatThrownBy(() -> place(r, link(), 1000)).isInstanceOf(ApiException.class);
		assertThat(balance(r.customer())).isEqualByComparingTo("10000");
	}

	@Test
	void rateRiseStopsLosingPackageButNeverChangesPriceOrReactivates() throws Exception {
		fx.refresh();
		ServicePackage p = ready("0", "Default", "1", 100, 10000, false).pkg();
		fx.setManually(adminId(), d("35000"), "test tăng");
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(reload(p).getUnitPrice()).isEqualByComparingTo(p.getUnitPrice());
		fx.setManually(adminId(), d("26370"), "test giảm");
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
	}

	@Test
	void manualRateNeedsAdminReasonAndSaneValue() throws Exception {
		String url = "/api/admin/partner/exchange-rate";
		String admin = adminToken();
		mvc.perform(auth(json(post(url), "{\"rate\":26520,\"reason\":\" \"}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(post(url), "{\"rate\":26.52,\"reason\":\"x\"}"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(json(post(url), "{\"rate\":26520,\"reason\":\"x\"}"), register().token())).andExpect(status().isForbidden());
		assertThat(rates.stored()).isNull();
		mvc.perform(auth(json(post(url), "{\"rate\":26520,\"reason\":\"theo đối tác\"}"), admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.rate").value("26520"));
		mvc.perform(auth(get(url), admin)).andExpect(jsonPath("$.source").value("Nhập tay"));
		mvc.perform(auth(post(url + "/refresh"), admin)).andExpect(jsonPath("$.rate").value("26370"));
	}

	@Test
	void manualRateIsAudited() throws Exception {
		Long admin = adminId();
		long before = auditCount();
		fx.setManually(admin, d("26520.25"), "  theo đối tác ");
		assertThat(auditCount()).isEqualTo(before + 1);
		var row = jdbc.queryForMap(
				"select actor_id, reason from audit_log where action = 'EXCHANGE_RATE_SET' order by id desc limit 1");
		assertThat(((Number) row.get("actor_id")).longValue()).isEqualTo(admin);
		assertThat(row.get("reason")).isEqualTo("theo đối tác");
		assertThat(jdbc.queryForObject(
				"select payload from audit_log where action = 'EXCHANGE_RATE_SET' order by id desc limit 1", String.class))
				.isEqualTo("before=;after=26520.25");
	}

	@Test
	void manualRateAcceptsAtMostTwoDecimals() throws Exception {
		Long admin = adminId();
		assertThat(fx.setManually(admin, d("26520.25"), "x").rate()).isEqualTo("26520.25");
		assertThatThrownBy(() -> fx.setManually(admin, d("26520.251"), "x")).isInstanceOf(ApiException.class);
		assertThat(rates.stored()).isEqualByComparingTo("26520.25");
	}

	@Test
	void rateChangeKeepsProfitablePackageOnSale() throws Exception {
		fx.refresh();
		ServicePackage p = ready("0", "Default", "1", 100, 10000, false).pkg();
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		fx.setManually(adminId(), d("26500"), "nhích nhẹ");
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(reload(p).getUnitPrice()).isEqualByComparingTo(p.getUnitPrice());
	}

	@Test
	void recheckCostsReturnsNumberOfStoppedPackages() throws Exception {
		fx.refresh();
		ServicePackage p = ready("0", "Default", "1", 100, 10000, false).pkg();
		testSettings.set(ExchangeRateService.RATE, "35000");
		Integer stopped = tx.execute(s -> catalogRefresh.recheckCosts());
		assertThat(stopped).isPositive();
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
	}

	@Test
	void rateWithoutTimestampIsStaleAndNotUsable() {
		testSettings.set(ExchangeRateService.RATE, "26370");
		assertThat(rates.stale()).isTrue();
		assertThat(rates.usable("USD")).isFalse();
	}

	@Test
	void adminViewShowsCostRateAndStaleOnlyForUsd() {
		assertThat(rates.view().rate()).isNull();
		assertThat(rates.view().costRate()).isNull();
		assertThat(rates.view().stale()).isTrue();
		assertThat(fx.refresh().costRate()).isEqualTo("26633.7");
		assertThat(rates.view().at()).isNotNull();
		assertThat(rates.view().stale()).isFalse();
		clearRate();
		testSettings.set(ExchangeRateService.CURRENCY, "VND");
		assertThat(rates.view().stale()).isFalse();
	}

	@Test
	void stopThresholdAlertsOncePerDrop() {
		fx.refresh();
		partnerStatus.check();
		long before = alertCount("partner_balance_stop");
		FAKE.respond("balance", Response.json("{\"balance\":\"0.5\",\"currency\":\"USD\"}"));
		partnerStatus.check();
		assertThat(alertCount("partner_balance_stop")).isEqualTo(before + 1);
		partnerStatus.check();
		assertThat(alertCount("partner_balance_stop")).isEqualTo(before + 1);
	}

	@Test
	void rateSourceMustBeFixedHttpsOrLoopbackInTest() {
		MockEnvironment env = new MockEnvironment();
		env.setActiveProfiles("test");
		FxProperties other = new FxProperties(URI.create("https://ty-gia.invalid/x"), null);
		assertThatThrownBy(() -> new FxRateClient(other, env)).isInstanceOf(IllegalStateException.class);
		FxProperties loopback = new FxProperties(URI.create("http://127.0.0.1:9/fx"), null);
		assertThatThrownBy(() -> new FxRateClient(loopback, new MockEnvironment()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void rateSourceDefaults() {
		FxProperties def = new FxProperties(null, null);
		assertThat(def.baseUrl()).isEqualTo(FxProperties.DEFAULT_BASE_URL);
		assertThat(def.timeout()).isEqualTo(Duration.ofSeconds(15));
		FxProperties custom = new FxProperties(URI.create("http://127.0.0.1:9/fx"), Duration.ofSeconds(2));
		assertThat(custom.baseUrl().getPort()).isEqualTo(9);
		assertThat(custom.timeout()).isEqualTo(Duration.ofSeconds(2));
	}

	private long auditCount() {
		return jdbc.queryForObject("select count(*) from audit_log where action = 'EXCHANGE_RATE_SET'", Long.class);
	}
}
