package com.viplikesub;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.jayway.jsonpath.JsonPath;

/**
 * Nền cho test tích hợp: Spring context thật + DB thật (H2 mặc định, MySQL với -Pmysql-it). Các test dùng chung DB nên
 * mỗi test tự tạo người dùng có tên ngẫu nhiên, không phụ thuộc dữ liệu của test khác.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class IntegrationTest {

	protected static final String ADMIN_USERNAME = "rootadmin";
	protected static final String ADMIN_PASSWORD = "rootadmin-password";
	private static final AtomicInteger SEQ = new AtomicInteger();

	@Autowired
	protected WebApplicationContext context;

	protected MockMvc mvc;

	/** Server smm17 giả loopback dùng chung cho mọi test tích hợp. Không test nào gọi đối tác thật. */
	protected static final FakeSmm17 FAKE = FakeSmm17.get();

	/** Server Telegram giả loopback. Không test nào gửi Telegram thật. */
	protected static final FakeTelegram TELEGRAM = FakeTelegram.get();

	@DynamicPropertySource
	static void partnerProperties(DynamicPropertyRegistry registry) {
		registry.add("partner.smm17.base-url", FAKE::url);
		registry.add("alert.telegram.base-url", TELEGRAM::url);
		registry.add("alert.telegram.bot-token", () -> FakeTelegram.TOKEN);
		registry.add("alert.telegram.chat-id", () -> FakeTelegram.CHAT);
	}

	@Autowired
	protected com.viplikesub.settings.SettingsService testSettings;

	@BeforeEach
	void setUpMvc() {
		// Bộ dữ liệu chung tính bằng VND; ExchangeRateTest tự đặt USD.
		testSettings.set("partner.currency", "VND");
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		FAKE.reset();
		TELEGRAM.reset();
	}

	protected record Account(Long id, String username, String email, String password, String token) {
	}

	protected static String uniqueName() {
		return "u" + SEQ.incrementAndGet() + "_" + Integer.toString(ThreadLocalRandom.current().nextInt(1 << 30), 36);
	}

	protected Account register() throws Exception {
		String username = uniqueName();
		String email = username + "@test.local";
		String password = "password-123";
		MvcResult r = mvc.perform(json(post("/api/auth/register"), """
				{"username":"%s","email":"%s","password":"%s"}""".formatted(username, email, password)))
				.andExpect(status().isCreated()).andReturn();
		String body = r.getResponse().getContentAsString();
		return new Account(((Number) JsonPath.read(body, "$.userId")).longValue(), username, email, password,
				JsonPath.read(body, "$.token"));
	}

	protected String login(String identifier, String password) throws Exception {
		MvcResult r = mvc.perform(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"%s"}""".formatted(identifier, password)))
				.andExpect(status().isOk()).andReturn();
		return JsonPath.read(r.getResponse().getContentAsString(), "$.token");
	}

	protected String adminToken() throws Exception {
		return login(ADMIN_USERNAME, ADMIN_PASSWORD);
	}

	protected Long adminId() throws Exception {
		MvcResult r = mvc.perform(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"%s"}""".formatted(ADMIN_USERNAME, ADMIN_PASSWORD))).andReturn();
		return ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.userId")).longValue();
	}

	protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String body) {
		return b.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	protected static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
		return b.header("Authorization", "Bearer " + token);
	}

	protected static String body(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString();
	}
}
