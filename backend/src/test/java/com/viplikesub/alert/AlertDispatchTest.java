package com.viplikesub.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.FakeTelegram;
import com.viplikesub.IntegrationTest;
import com.viplikesub.common.UrlPolicy;
import com.viplikesub.settings.SettingsService;

import tools.jackson.databind.ObjectMapper;

class AlertDispatchTest extends IntegrationTest {

	@Autowired
	AlertService alerts;

	@Autowired
	AlertRepository repo;

	@Autowired
	AlertDispatchWorker worker;

	@Autowired
	TelegramSender sender;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	ObjectMapper mapper;

	@Autowired
	SettingsService settings;

	@BeforeEach
	void onlyThisTestsAlertsArePending() {
		// DB dùng chung: cảnh báo của test khác coi như đã xử lý.
		jdbc.update("update alerts set skipped = true where sent_at is null");
	}

	private Alert latest(String code) {
		return repo.findByCodeOrderByIdAsc(code).getLast();
	}

	@Test
	void sendsWarnAndCriticalSkipsInfo() {
		alerts.raise(Alert.Level.WARN, "t_warn", "Số dư thấp");
		alerts.raise(Alert.Level.CRITICAL, "t_crit", "Đơn #1 cần kiểm tra");
		alerts.raise(Alert.Level.INFO, "t_info", "Chỉ để xem");

		assertThat(worker.runOnce()).isEqualTo(2);
		assertThat(TELEGRAM.messages()).hasSize(2);
		assertThat(TELEGRAM.messages()).allSatisfy(m -> assertThat(m).contains("\"chat_id\":\"" + FakeTelegram.CHAT + "\""));
		assertThat(TELEGRAM.messages().get(0)).contains("Cảnh báo").contains("Số dư thấp");
		assertThat(TELEGRAM.messages().get(1)).contains("NGHIÊM TRỌNG").contains("Đơn #1 cần kiểm tra");
		assertThat(latest("t_warn").getSentAt()).isNotNull();
		assertThat(latest("t_info").isSkipped()).isTrue();
		assertThat(latest("t_info").getSentAt()).isNull();

		assertThat(worker.runOnce()).isZero(); // không gửi lại
		assertThat(TELEGRAM.messages()).hasSize(2);
	}

	@Test
	void orderNoticeIsSentInOrderOfCreation() {
		alerts.raise(Alert.Level.INFO, Alert.ORDER_NEW, "Đơn mới #T-DISPATCH — Đã gửi");
		alerts.raise(Alert.Level.INFO, "t_info2", "Chỉ để xem");
		alerts.raise(Alert.Level.WARN, "t_warn2", "Số dư thấp");

		assertThat(worker.runOnce()).isEqualTo(2);
		assertThat(TELEGRAM.messages()).hasSize(2);
		// Đúng thứ tự phát sinh, không xếp theo mức.
		assertThat(TELEGRAM.messages().get(0)).contains("Đơn hàng").contains("Đơn mới #T-DISPATCH");
		assertThat(TELEGRAM.messages().get(1)).contains("Cảnh báo").contains("Số dư thấp");
		assertThat(latest(Alert.ORDER_NEW).getSentAt()).isNotNull();
		assertThat(latest("t_info2").isSkipped()).isTrue();
	}

	@Test
	void rateLimitStopsTheRoundWithoutCountingAnAttempt() {
		alerts.raise(Alert.Level.WARN, "t_rl1", "a");
		alerts.raise(Alert.Level.WARN, "t_rl2", "b");
		TELEGRAM.respond(429, "{\"ok\":false,\"error_code\":429,\"parameters\":{\"retry_after\":5}}", 0);

		assertThat(worker.runOnce()).isZero();
		assertThat(TELEGRAM.messages()).hasSize(1); // dừng ngay sau tin bị 429
		assertThat(latest("t_rl1").getSendAttempts()).isZero();
		assertThat(latest("t_rl1").getSendError()).contains("429");
		assertThat(latest("t_rl1").isSkipped()).isFalse();
		assertThat(latest("t_rl2").getSendAttempts()).isZero();

		for (int i = 0; i < AlertDispatchWorker.MAX_ATTEMPTS + 2; i++) {
			worker.runOnce(); // 429 kéo dài cũng không làm mất tin
		}
		assertThat(latest("t_rl1").isSkipped()).isFalse();

		TELEGRAM.reset();
		assertThat(worker.runOnce()).isEqualTo(2);
		assertThat(latest("t_rl1").getSentAt()).isNotNull();
		assertThat(latest("t_rl2").getSentAt()).isNotNull();
	}

	@Test
	void adminListCanHideOrShowOnlyOrderNotices() throws Exception {
		alerts.raise(Alert.Level.INFO, Alert.ORDER_NEW, "Đơn mới #T-FILTER — lọc");
		alerts.raise(Alert.Level.WARN, "t_filter", "Cảnh báo lọc");
		String admin = adminToken();

		String others = body(mvc.perform(auth(get("/api/admin/alerts").param("kind", "OTHERS").param("size", "200"), admin))
				.andExpect(status().isOk()).andReturn());
		assertThat(others).contains("Cảnh báo lọc").doesNotContain(Alert.ORDER_NEW);

		String onlyOrders = body(mvc.perform(auth(get("/api/admin/alerts").param("kind", "ORDERS").param("size", "200"), admin))
				.andExpect(status().isOk()).andReturn());
		assertThat(onlyOrders).contains("Đơn mới #T-FILTER").doesNotContain("t_filter");

		String all = body(mvc.perform(auth(get("/api/admin/alerts").param("size", "200"), admin))
				.andExpect(status().isOk()).andReturn());
		assertThat(all).contains("Đơn mới #T-FILTER").contains("Cảnh báo lọc");

		mvc.perform(auth(get("/api/admin/alerts").param("kind", "XYZ"), admin)).andExpect(status().isBadRequest());
	}

	@Test
	void failuresAreRetriedThenSkippedAndTokenIsMasked() {
		alerts.raise(Alert.Level.WARN, "t_fail", "x");
		TELEGRAM.respond(500, "bad token " + FakeTelegram.TOKEN, 0);
		worker.runOnce();
		Alert a = latest("t_fail");
		assertThat(a.getSentAt()).isNull();
		assertThat(a.getSendAttempts()).isEqualTo(1);
		assertThat(a.getSendError()).contains("HTTP 500").doesNotContain(FakeTelegram.TOKEN).contains("***");

		for (int i = 2; i <= AlertDispatchWorker.MAX_ATTEMPTS; i++) {
			worker.runOnce();
		}
		assertThat(latest("t_fail").getSendAttempts()).isEqualTo(AlertDispatchWorker.MAX_ATTEMPTS);
		assertThat(latest("t_fail").isSkipped()).isTrue();
		int before = TELEGRAM.messages().size();
		worker.runOnce();
		assertThat(TELEGRAM.messages()).hasSize(before);
	}

	@Test
	void okFalseAndTimeoutAreFailuresThenSuccessLater() {
		alerts.raise(Alert.Level.CRITICAL, "t_retry", "y");
		TELEGRAM.respond(200, "{\"ok\":false,\"description\":\"chat not found\"}", 0);
		worker.runOnce();
		assertThat(latest("t_retry").getSendError()).contains("chat not found");
		TELEGRAM.respond(200, "{\"ok\":true}", 3000); // > timeout 2s
		worker.runOnce();
		assertThat(latest("t_retry").getSendAttempts()).isEqualTo(2);
		TELEGRAM.reset();
		worker.runOnce();
		assertThat(latest("t_retry").getSentAt()).isNotNull();
	}

	@Test
	void notConfiguredMakesNoCallsAndKeepsAlertsPending() {
		var empty = new TelegramProperties(URI.create(TELEGRAM.url()), "", "", null);
		var unconfigured = new TelegramSender(empty, mapper, new MockEnvironment().withProperty("x", "y"));
		var w = new AlertDispatchWorker(repo, unconfigured, settings, tx);
		alerts.raise(Alert.Level.CRITICAL, "t_unconf", "z");
		assertThat(w.runOnce()).isZero();
		assertThat(TELEGRAM.messages()).isEmpty();
		assertThat(latest("t_unconf").isSkipped()).isFalse();
		assertThat(unconfigured.send("x").ok()).isFalse();
		assertThat(TELEGRAM.messages()).isEmpty();
	}

	@Test
	void refusesInsideTransaction() {
		assertThatThrownBy(() -> tx.executeWithoutResult(s -> sender.send("x"))).isInstanceOf(IllegalStateException.class);
		assertThat(TELEGRAM.messages()).isEmpty();
	}

	@Test
	void baseUrlPolicy() {
		String[] none = {};
		String[] test = { "test" };
		assertThatCode(() -> UrlPolicy.validate(TelegramProperties.DEFAULT_BASE_URL, TelegramProperties.DEFAULT_BASE_URL,
				none, "x")).doesNotThrowAnyException();
		assertThatThrownBy(() -> UrlPolicy.validate(URI.create("http://127.0.0.1:1"), TelegramProperties.DEFAULT_BASE_URL,
				none, "x")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> UrlPolicy.validate(URI.create("https://evil.example"), TelegramProperties.DEFAULT_BASE_URL,
				test, "x")).isInstanceOf(IllegalStateException.class);
		assertThat(new TelegramProperties(null, FakeTelegram.TOKEN, "1", null).toString()).doesNotContain(FakeTelegram.TOKEN);
	}

	@Test
	void adminTestButtonAndSettingsNeverLeakToken() throws Exception {
		String admin = adminToken();
		String res = body(mvc.perform(auth(post("/api/admin/settings/telegram-test"), admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true)).andReturn());
		assertThat(res).doesNotContain(FakeTelegram.TOKEN);
		assertThat(TELEGRAM.messages()).hasSize(1);
		TELEGRAM.respond(401, "Unauthorized " + FakeTelegram.TOKEN, 0);
		String failed = body(mvc.perform(auth(post("/api/admin/settings/telegram-test"), admin))
				.andExpect(jsonPath("$.ok").value(false)).andReturn());
		assertThat(failed).doesNotContain(FakeTelegram.TOKEN);
		String settingsBody = body(mvc.perform(auth(get("/api/admin/settings"), admin))
				.andExpect(jsonPath("$.telegramConfigured").value(true)).andReturn());
		assertThat(settingsBody).doesNotContain(FakeTelegram.TOKEN).doesNotContain(FakeTelegram.CHAT);
	}
}
