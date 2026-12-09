package com.viplikesub.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.viplikesub.IntegrationTest;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.settings.SiteImageService;

/** Ảnh QR tài khoản nhận tiền, lưu ý nạp tiền, thông tin người chuyển, tổng đã nạp và lọc ngày. */
class TopupQrSenderApiTest extends IntegrationTest {

	static final byte[] PNG = png(200);

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	SettingsService settings;

	@AfterEach
	void cleanUp() {
		jdbc.update("delete from site_images");
		settings.set(SettingsService.TOPUP_NOTICE, "");
	}

	static byte[] png(int size) {
		byte[] b = new byte[size];
		byte[] sig = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
		System.arraycopy(sig, 0, b, 0, sig.length);
		return b;
	}

	static byte[] webp() {
		byte[] b = new byte[64];
		System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
		System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 4);
		return b;
	}

	private MockHttpServletRequestBuilder upload(byte[] data, String declaredType) {
		return put("/api/admin/settings/bank/qr").contentType(declaredType).content(data);
	}

	private long audits(String action) {
		return jdbc.queryForObject("select count(*) from audit_log where action = ?", Long.class, action);
	}

	@Test
	void adminUploadsReplacesAndDeletesQr() throws Exception {
		String admin = adminToken();
		var customer = register();
		mvc.perform(auth(get("/api/topup-info"), customer.token())).andExpect(jsonPath("$.qrVersion").isEmpty());
		mvc.perform(auth(get("/api/topup-qr"), customer.token())).andExpect(status().isNotFound());
		long uploads = audits("SITE_IMAGE_UPLOAD");

		String v1 = JsonPath.read(body(mvc.perform(auth(upload(PNG, "image/png"), admin)).andExpect(status().isOk())
				.andReturn()), "$.qrVersion");
		assertThat(v1).endsWith("Z");
		assertThat(audits("SITE_IMAGE_UPLOAD")).isEqualTo(uploads + 1);
		mvc.perform(auth(get("/api/topup-info"), customer.token())).andExpect(jsonPath("$.qrVersion").value(v1));
		mvc.perform(auth(get("/api/admin/settings/bank"), admin)).andExpect(jsonPath("$.qrVersion").value(v1));
		mvc.perform(auth(get("/api/topup-qr"), customer.token())).andExpect(status().isOk())
				.andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"));

		// Thay bằng WebP, Content-Type khai sai: server nhận dạng theo nội dung.
		long replaces = audits("SITE_IMAGE_REPLACE");
		byte[] w = webp();
		mvc.perform(auth(upload(w, "application/octet-stream"), admin)).andExpect(status().isOk());
		assertThat(audits("SITE_IMAGE_REPLACE")).isEqualTo(replaces + 1);
		mvc.perform(auth(get("/api/topup-qr"), customer.token())).andExpect(content().contentType("image/webp"))
				.andExpect(content().bytes(w));

		long deletes = audits("SITE_IMAGE_DELETE");
		mvc.perform(auth(delete("/api/admin/settings/bank/qr"), admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.qrVersion").isEmpty());
		assertThat(audits("SITE_IMAGE_DELETE")).isEqualTo(deletes + 1);
		mvc.perform(auth(get("/api/topup-qr"), customer.token())).andExpect(status().isNotFound());
		mvc.perform(auth(delete("/api/admin/settings/bank/qr"), admin)).andExpect(status().isNotFound());
		assertThat(audits("SITE_IMAGE_DELETE")).isEqualTo(deletes + 1);
	}

	@Test
	void onlyPngJpegWebpUpToOneMegabyte() throws Exception {
		String admin = adminToken();
		byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>".getBytes(StandardCharsets.UTF_8);
		byte[] gif = "GIF89a....".getBytes(StandardCharsets.US_ASCII);
		byte[] text = "khong phai anh".getBytes(StandardCharsets.UTF_8);
		byte[] riffNotWebp = Arrays.copyOf("RIFF....WAVE".getBytes(StandardCharsets.US_ASCII), 64);
		byte[] tooShortPng = Arrays.copyOf(PNG, 7);
		for (byte[] bad : new byte[][] { svg, gif, text, riffNotWebp, tooShortPng }) {
			mvc.perform(auth(upload(bad, "image/png"), admin)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.fields.file").value("Chỉ nhận ảnh PNG, JPEG hoặc WebP"));
		}
		mvc.perform(auth(upload(new byte[0], "image/png"), admin)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.file").value("Chọn ảnh để tải lên"));
		mvc.perform(auth(put("/api/admin/settings/bank/qr"), admin)).andExpect(status().isBadRequest());
		mvc.perform(auth(upload(png(SiteImageService.MAX_BYTES + 1), "image/png"), admin))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.file").value("Ảnh tối đa 1 MB"));
		assertThat(jdbc.queryForObject("select count(*) from site_images", Long.class)).isZero();

		// Đúng 1 MB, JPEG: nhận.
		byte[] jpeg = new byte[SiteImageService.MAX_BYTES];
		jpeg[0] = (byte) 0xFF;
		jpeg[1] = (byte) 0xD8;
		jpeg[2] = (byte) 0xFF;
		mvc.perform(auth(upload(jpeg, "image/jpeg"), admin)).andExpect(status().isOk());
		mvc.perform(auth(get("/api/topup-qr"), admin)).andExpect(content().contentType("image/jpeg"));
	}

	@Test
	void customerAndAnonymousCannotChangeQr() throws Exception {
		var customer = register();
		mvc.perform(auth(upload(PNG, "image/png"), customer.token())).andExpect(status().isForbidden());
		mvc.perform(auth(delete("/api/admin/settings/bank/qr"), customer.token())).andExpect(status().isForbidden());
		mvc.perform(upload(PNG, "image/png")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/topup-qr")).andExpect(status().isUnauthorized());
		assertThat(jdbc.queryForObject("select count(*) from site_images", Long.class)).isZero();
	}

	@Test
	void noticeIsSavedTrimmedBoundedAndShownToCustomers() throws Exception {
		String admin = adminToken();
		var customer = register();
		String bank = "\"bankName\":\"Vietcombank\",\"accountNumber\":\"0123456789\",\"accountName\":\"NGUYEN VAN A\"";
		mvc.perform(json(auth(put("/api/admin/settings/bank"), admin), "{" + bank + ",\"notice\":\"  Cộng tiền trong 5-15 phút  \"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notice").value("Cộng tiền trong 5-15 phút"));
		mvc.perform(auth(get("/api/topup-info"), customer.token()))
				.andExpect(jsonPath("$.notice").value("Cộng tiền trong 5-15 phút"))
				.andExpect(jsonPath("$.accountNumber").value("0123456789"));
		mvc.perform(json(auth(put("/api/admin/settings/bank"), admin), "{" + bank + ",\"notice\":\"" + "x".repeat(501) + "\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.notice").exists());
		mvc.perform(json(auth(put("/api/admin/settings/bank"), admin), "{" + bank + ",\"notice\":\"" + "x".repeat(500) + "\"}"))
				.andExpect(status().isOk());
		// Không gửi notice: xoá lưu ý.
		mvc.perform(json(auth(put("/api/admin/settings/bank"), admin), "{" + bank + "}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notice").value(""));
	}

	@Test
	void senderFlowsToAdminListAndIsRemembered() throws Exception {
		var customer = register();
		String admin = adminToken();
		mvc.perform(auth(get("/api/me/wallet/summary"), customer.token())).andExpect(jsonPath("$.tier").value("REGULAR"))
				.andExpect(jsonPath("$.totalTopup").value("0.00")).andExpect(jsonPath("$.senderName").isEmpty());

		mvc.perform(json(auth(post("/api/me/topups"), customer.token()), "{\"amount\":20000}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.senderName").exists());
		// remember mặc định có.
		String created = body(mvc.perform(json(auth(post("/api/me/topups"), customer.token()),
				"{\"amount\":20000,\"senderName\":\"PHAN TIEN TIEN\",\"senderBank\":\"MB Bank\"}"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.senderName").value("PHAN TIEN TIEN"))
				.andExpect(jsonPath("$.senderBank").value("MB Bank")).andReturn());
		Integer id = JsonPath.read(created, "$.id");
		mvc.perform(auth(get("/api/me/wallet/summary"), customer.token()))
				.andExpect(jsonPath("$.senderName").value("PHAN TIEN TIEN"))
				.andExpect(jsonPath("$.senderBank").value("MB Bank"));
		mvc.perform(json(auth(post("/api/me/topups"), customer.token()),
				"{\"amount\":30000,\"senderName\":\"TEN KHAC\",\"remember\":false}")).andExpect(status().isCreated());
		mvc.perform(auth(get("/api/me/wallet/summary"), customer.token()))
				.andExpect(jsonPath("$.senderName").value("PHAN TIEN TIEN"));

		// Admin thấy và tìm được theo tên người chuyển.
		mvc.perform(auth(get("/api/admin/topups").param("q", "phan tien"), admin))
				.andExpect(jsonPath("$.items[0].id").value(id))
				.andExpect(jsonPath("$.items[0].senderName").value("PHAN TIEN TIEN"))
				.andExpect(jsonPath("$.items[0].senderBank").value("MB Bank"));
		mvc.perform(auth(post("/api/admin/topups/" + id + "/approve"), admin)).andExpect(status().isOk());
		mvc.perform(auth(get("/api/me/wallet/summary"), customer.token()))
				.andExpect(jsonPath("$.totalTopup").value("20000.00"));

		// Lọc ngày theo giờ Việt Nam, tính cả 2 đầu.
		String today = LocalDate.now(WalletController.VN).toString();
		String tomorrow = LocalDate.now(WalletController.VN).plusDays(1).toString();
		mvc.perform(auth(get("/api/me/topups").param("from", today).param("to", today), customer.token()))
				.andExpect(jsonPath("$.total").value(2));
		mvc.perform(auth(get("/api/me/topups/total").param("from", today).param("to", today), customer.token()))
				.andExpect(jsonPath("$.approvedTotal").value("20000.00"));
		mvc.perform(auth(get("/api/me/topups").param("from", tomorrow), customer.token()))
				.andExpect(jsonPath("$.total").value(0));
		mvc.perform(auth(get("/api/me/topups/total").param("from", tomorrow), customer.token()))
				.andExpect(jsonPath("$.approvedTotal").value("0.00"));
		mvc.perform(auth(get("/api/me/topups/total"), customer.token()))
				.andExpect(jsonPath("$.approvedTotal").value("20000.00"));
		mvc.perform(auth(get("/api/me/topups").param("from", tomorrow).param("to", today), customer.token()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.from").exists());
		mvc.perform(auth(get("/api/me/topups").param("from", "2026-13-01"), customer.token()))
				.andExpect(status().isBadRequest());

		// Khách khác không thấy.
		var other = register();
		mvc.perform(auth(get("/api/me/topups"), other.token())).andExpect(jsonPath("$.total").value(0));
		mvc.perform(auth(get("/api/me/wallet/summary"), other.token())).andExpect(jsonPath("$.senderName").isEmpty())
				.andExpect(jsonPath("$.totalTopup").value("0.00"));
	}

	@Test
	void dayBoundariesUseVietnamTime() {
		LocalDate d = LocalDate.of(2026, 12, 9);
		assertThat(WalletController.startUtc(d)).isEqualTo("2026-12-08T17:00");
		assertThat(WalletController.endUtc(d)).isEqualTo("2026-12-09T17:00");
		assertThat(WalletController.startUtc(null)).isNull();
		assertThat(WalletController.endUtc(null)).isNull();
	}
}
