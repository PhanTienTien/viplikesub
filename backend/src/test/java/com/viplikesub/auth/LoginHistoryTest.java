package com.viplikesub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.viplikesub.IntegrationTest;
import com.viplikesub.common.Times;

class LoginHistoryTest extends IntegrationTest {

	static final String CHROME_WIN = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
			+ "Chrome/131.0.0.0 Safari/537.36";

	@Autowired
	LoginHistoryRepository repo;

	@Autowired
	LoginHistoryService service;

	@Autowired
	JdbcTemplate jdbc;

	private List<LoginHistory> of(Long userId) {
		return repo.findAll().stream().filter(h -> h.getUserId().equals(userId)).toList();
	}

	private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder b, String ip, String ua) {
		b.with(r -> {
			r.setRemoteAddr(ip);
			return r;
		});
		return ua == null ? b : b.header("User-Agent", ua);
	}

	private void loginFrom(String identifier, String password, String ip, String ua, int expectStatus) throws Exception {
		mvc.perform(from(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"%s"}""".formatted(identifier, password)), ip, ua))
				.andExpect(status().is(expectStatus));
	}

	@Test
	void registerAndSuccessfulLoginAreRecordedWithIpAndDevice() throws Exception {
		Account a = register();
		assertThat(of(a.id())).singleElement().satisfies(h -> assertThat(h.getKind()).isEqualTo(LoginHistory.Kind.REGISTER));

		loginFrom(a.username(), a.password(), "203.0.113.9", CHROME_WIN, 200);
		List<LoginHistory> rows = of(a.id());
		assertThat(rows).hasSize(2);
		LoginHistory h = rows.getLast();
		assertThat(h.getKind()).isEqualTo(LoginHistory.Kind.LOGIN);
		assertThat(h.getIp()).isEqualTo("203.0.113.9");
		assertThat(h.getDevice()).isEqualTo("Chrome 131 · Windows");
		assertThat(h.getUserAgent()).isEqualTo(CHROME_WIN);
		assertThat(h.getCreatedAt()).isNotNull();
	}

	@Test
	void failedLockedUnknownAndPasswordChangeAreNotRecorded() throws Exception {
		Account a = register();
		int before = of(a.id()).size();

		loginFrom(a.username(), "sai-mat-khau", "198.51.100.1", CHROME_WIN, 401);
		loginFrom("khong-ton-tai-" + a.username(), "x-password", "198.51.100.1", CHROME_WIN, 401);

		mvc.perform(auth(json(post("/api/me/password"), """
				{"currentPassword":"%s","newPassword":"new-password-456"}""".formatted(a.password())), a.token()))
				.andExpect(status().isOk());
		assertThat(of(a.id())).hasSize(before);

		jdbc.update("update users set locked = true where id = ?", a.id());
		loginFrom(a.username(), "new-password-456", "198.51.100.1", CHROME_WIN, 403);
		assertThat(of(a.id())).hasSize(before);
	}

	@Test
	void spoofedForwardedForIsIgnoredOutsideProd() throws Exception {
		Account a = register();
		mvc.perform(from(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"%s"}""".formatted(a.username(), a.password())), "192.0.2.7", null)
				.header("X-Forwarded-For", "1.2.3.4")).andExpect(status().isOk());
		LoginHistory h = of(a.id()).getLast();
		assertThat(h.getIp()).isEqualTo("192.0.2.7");
		assertThat(h.getDevice()).isEqualTo(UserAgents.UNKNOWN);
		assertThat(h.getUserAgent()).isNull();
	}

	@Test
	void longUserAgentIsCut() throws Exception {
		Account a = register();
		loginFrom(a.username(), a.password(), "192.0.2.8", CHROME_WIN + " x".repeat(400), 200);
		assertThat(of(a.id()).getLast().getUserAgent()).hasSize(LoginHistory.UA_MAX).startsWith(CHROME_WIN);
	}

	@Test
	void customerSeesOnlyOwnHistoryWithoutRawUserAgent() throws Exception {
		Account a = register();
		Account b = register();
		loginFrom(a.username(), a.password(), "203.0.113.20", CHROME_WIN, 200);
		loginFrom(b.username(), b.password(), "203.0.113.21", CHROME_WIN, 200);

		String mine = body(mvc.perform(auth(get("/api/me/logins"), a.token()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.items[0].kind").value("LOGIN"))
				.andExpect(jsonPath("$.items[0].ip").value("203.0.113.20"))
				.andExpect(jsonPath("$.items[0].device").value("Chrome 131 · Windows"))
				.andExpect(jsonPath("$.items[1].kind").value("REGISTER"))
				.andReturn());
		assertThat(mine).doesNotContain("203.0.113.21").doesNotContain("userAgent").doesNotContain("AppleWebKit");

		mvc.perform(get("/api/me/logins")).andExpect(status().isUnauthorized());
	}

	@Test
	void adminSeesAllAndCanFilterByUsernameOrIp() throws Exception {
		Account a = register();
		loginFrom(a.username(), a.password(), "203.0.113.30", CHROME_WIN, 200);
		String admin = adminToken();

		mvc.perform(auth(get("/api/admin/logins").param("q", a.username().toUpperCase()), admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.items[0].username").value(a.username()))
				.andExpect(jsonPath("$.items[0].ip").value("203.0.113.30"))
				.andExpect(jsonPath("$.items[0].userAgent").value(CHROME_WIN));

		mvc.perform(auth(get("/api/admin/logins").param("q", "203.0.113.30"), admin))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].username").value(a.username()));

		mvc.perform(auth(get("/api/admin/logins"), a.token())).andExpect(status().isForbidden());
	}

	@Test
	void cleanupRemovesOnlyRecordsOlderThan90Days() throws Exception {
		Account a = register();
		loginFrom(a.username(), a.password(), "203.0.113.40", CHROME_WIN, 200);
		List<LoginHistory> rows = of(a.id());
		LocalDateTime now = Times.now();
		jdbc.update("update login_history set created_at = ? where id = ?", now.minusDays(91), rows.get(0).getId());
		jdbc.update("update login_history set created_at = ? where id = ?", now.minusDays(89), rows.get(1).getId());

		assertThat(service.cleanup()).isGreaterThanOrEqualTo(1);
		assertThat(of(a.id())).extracting(LoginHistory::getId).containsExactly(rows.get(1).getId());
		assertThat(service.cleanup()).isZero();
	}
}
