package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.audit.AuditLogRepository;
import com.viplikesub.common.ApiException;

class ReviewAndApiTest extends OrderIntegrationTest {

	@Autowired
	ReviewService review;

	@Autowired
	AuditLogRepository audit;

	private Order needsReview(Ready r, String link) {
		Order o = place(r, link, 1000);
		FAKE.respond("add", new Response(500, "x", 0));
		submitWorker.runOnce();
		FAKE.reset();
		return o;
	}

	@Test
	void attachExistingPartnerOrderAfterVerification() throws Exception {
		Ready r = ready("100000");
		Order o = needsReview(r, link());
		Long admin = adminId();

		assertThatThrownBy(() -> review.attach(admin, o.getId(), "123", " ")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> review.attach(admin, o.getId(), "12 3", "x")).isInstanceOfSatisfying(
				ApiException.class, e -> assertThat(e.getFields()).containsKey("partnerOrderId"));
		// Đối tác không nhận ra mã.
		assertThatThrownBy(() -> review.attach(admin, o.getId(), "777001", "đã thấy trên đối tác"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("partnerOrderId"));
		// Đối tác sập khi xác minh.
		FAKE.respond("status", new Response(500, "down", 0));
		assertThatThrownBy(() -> review.attach(admin, o.getId(), "777001", "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
		FAKE.reset();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);

		FAKE.status("777001", "In progress", 500);
		var ok = review.attach(admin, o.getId(), "777001", "đã thấy đơn trên smm17");
		assertThat(ok.status()).isEqualTo("In progress");
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);
		assertThat(submission(o).getPartnerOrderId()).isEqualTo("777001");
		assertThat(audit.findByTargetTypeAndTargetIdOrderByIdAsc("order", o.getId().toString()))
				.extracting("action").containsExactly("ORDER_REVIEW_ATTACH");

		// Không gắn được lần nữa (không còn ở NEEDS_REVIEW) và mã đã dùng không gắn cho đơn khác.
		assertThatThrownBy(() -> review.attach(admin, o.getId(), "777001", "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		Order other = needsReview(r, link());
		assertThatThrownBy(() -> review.attach(admin, other.getId(), "777001", "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("partnerOrderId"));
	}

	@Test
	void grantExactlyOneMoreAttempt() throws Exception {
		Ready r = ready("100000");
		String link = link();
		Order o = needsReview(r, link);
		Long admin = adminId();
		review.grantOneMoreAttempt(admin, o.getId(), "đã kiểm tra: đối tác chưa có đơn");
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.QUEUED);
		assertThat(submission(o).getMaxAttempts()).isEqualTo(2);

		FAKE.respond("add", new Response(429, "", 0)); // thất bại lần nữa: không được gửi thêm
		submitWorker.runOnce();
		makeRetryDue(o);
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link)).hasSize(1);
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.REJECTED);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
	}

	@Test
	void reviewActionsOnlyForNeedsReviewOrders() throws Exception {
		Ready r = ready("100000");
		Order queued = place(r, link(), 1000);
		Long admin = adminId();
		assertThatThrownBy(() -> review.refund(admin, queued.getId(), "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		assertThatThrownBy(() -> review.grantOneMoreAttempt(admin, queued.getId(), "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		assertThat(balance(r.customer())).isEqualByComparingTo("99950.00");

		// Đơn cần kiểm tra vì lỗi đồng bộ (đã có mã đối tác): không được cấp thêm lượt gửi.
		submitWorker.runOnce();
		String pid = submission(queued).getPartnerOrderId();
		FAKE.statusError(pid);
		syncWorker.runOnce();
		syncWorker.runOnce();
		syncWorker.runOnce();
		assertThat(order(queued).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		assertThatThrownBy(() -> review.grantOneMoreAttempt(admin, queued.getId(), "x"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("not_retryable"));
	}

	@Test
	void customerApiNeverLeaksPartnerDataAndHasNoCancel() throws Exception {
		Ready r = ready("100000");
		String token = login(r.customer().username(), r.customer().password());
		String services = body(mvc.perform(auth(get("/api/services"), token)).andExpect(status().isOk()).andReturn());
		// Dữ liệu test đặt tên dịch vụ "Dịch vụ <mã>", nên kiểm theo khoá JSON thay vì chuỗi mã.
		assertThat(services).contains("\"unitPrice\":\"0.05\"").doesNotContain("serviceId").doesNotContain("\"rate\"")
				.doesNotContain("costPerUnit").doesNotContain("partner").doesNotContain("Default");

		mvc.perform(json(auth(post("/api/orders/quote"), token),
				"{\"packageId\":%d,\"quantity\":1000}".formatted(r.pkg().getId())))
				.andExpect(jsonPath("$.total").value("50.00"))
				.andExpect(jsonPath("$.unitPrice").value("0.05"));
		String placed = body(mvc.perform(json(auth(post("/api/orders"), token),
				"{\"packageId\":%d,\"link\":\"%s\",\"quantity\":1000,\"note\":\"riêng tư\"}".formatted(r.pkg().getId(), link())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("QUEUED"))
				.andExpect(jsonPath("$.total").value("50.00"))
				.andReturn());
		Integer id = com.jayway.jsonpath.JsonPath.read(placed, "$.id");
		submitWorker.runOnce();
		String mine = body(mvc.perform(auth(get("/api/orders"), token)).andExpect(jsonPath("$.items[0].status").value("PROCESSING")).andReturn());
		assertThat(mine).doesNotContain(submission(order(orders.findById(id.longValue()).orElseThrow())).getPartnerOrderId())
				.doesNotContain("partner").doesNotContain("serviceId").doesNotContain("submission");

		// Không có API huỷ / đổi trạng thái.
		mvc.perform(auth(delete("/api/orders/" + id), token)).andExpect(status().is4xxClientError());
		mvc.perform(auth(post("/api/orders/" + id + "/cancel"), token)).andExpect(status().is4xxClientError());
		mvc.perform(json(auth(put("/api/admin/orders/" + id), adminToken()), "{\"status\":\"COMPLETED\"}"))
				.andExpect(status().is4xxClientError());
		mvc.perform(auth(get("/api/admin/orders").param("q", "#" + id), token)).andExpect(status().isForbidden());

		// Đơn của khách khác không xem được.
		Account other = register();
		mvc.perform(auth(get("/api/orders/" + id), other.token())).andExpect(status().isNotFound());
	}

	@Test
	void maintenanceMessageIsGenericForCustomer() throws Exception {
		Ready r = ready("100000");
		String token = login(r.customer().username(), r.customer().password());
		var settings = context.getBean(com.viplikesub.settings.SettingsService.class);
		settings.set("partner.balance_at", "");
		String res = body(mvc.perform(json(auth(post("/api/orders"), token),
				"{\"packageId\":%d,\"link\":\"%s\",\"quantity\":1000}".formatted(r.pkg().getId(), link())))
				.andExpect(status().isServiceUnavailable()).andReturn());
		assertThat(res).contains("Dịch vụ đang bảo trì").doesNotContainIgnoringCase("smm17");
		partnerStatus.check();
	}

	@Test
	void adminApiListsAndReviewsWithReason() throws Exception {
		Ready r = ready("100000");
		Order o = needsReview(r, link());
		String admin = adminToken();
		mvc.perform(auth(get("/api/admin/orders").param("status", "NEEDS_REVIEW").param("q", "#" + o.getId()), admin))
				.andExpect(jsonPath("$.total").value(1))
				.andExpect(jsonPath("$.items[0].submissionState").value("UNKNOWN"))
				.andExpect(jsonPath("$.items[0].partnerServiceId").value(r.pkg().getPartnerServiceId()));
		// Chỉ lọc theo trạng thái (không có chuỗi tìm) — như trang "Đơn cần kiểm tra".
		String onlyStatus = body(mvc.perform(auth(get("/api/admin/orders").param("status", "NEEDS_REVIEW"), admin))
				.andExpect(status().isOk()).andReturn());
		assertThat(onlyStatus).contains("\"id\":" + o.getId());
		mvc.perform(auth(get("/api/admin/orders"), admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isArray());
		mvc.perform(auth(get("/api/admin/orders/needs-review-count"), admin)).andExpect(status().isOk());
		mvc.perform(json(auth(post("/api/admin/orders/" + o.getId() + "/review/refund"), admin), "{\"reason\":\"\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(json(auth(post("/api/admin/orders/" + o.getId() + "/review/refund"), admin),
				"{\"reason\":\"đã kiểm tra, đối tác không có đơn\"}")).andExpect(status().isOk());
		mvc.perform(json(auth(post("/api/admin/orders/" + o.getId() + "/review/refund"), admin), "{\"reason\":\"lần 2\"}"))
				.andExpect(status().isConflict());
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertThat(FakeSmm17.KEY).isNotBlank();
	}

	private void assertSingleAudit(Order o, String action, Long admin, String reason, String payload) {
		var logs = audit.findByTargetTypeAndTargetIdOrderByIdAsc("order", o.getId().toString());
		assertThat(logs).hasSize(1);
		assertThat(logs.getFirst().getAction()).isEqualTo(action);
		assertThat(logs.getFirst().getActorId()).isEqualTo(admin);
		assertThat(logs.getFirst().getReason()).isEqualTo(reason);
		assertThat(logs.getFirst().getPayload()).isEqualTo(payload);
	}

	@Test
	void refundClosesOrderAndIsAudited() throws Exception {
		Ready r = ready("100000");
		Order o = needsReview(r, link());
		Long admin = adminId();
		review.refund(admin, o.getId(), "  đối tác không có đơn ");
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.REJECTED);
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.REJECTED);
		assertThat(submission(o).getLastError()).isEqualTo("Admin hoàn tiền: đối tác không có đơn");
		assertSingleAudit(o, "ORDER_REVIEW_REFUND", admin, "đối tác không có đơn", "amount=50.00");
		// Lần 2 bị từ chối: không hoàn thêm, không ghi thêm lịch sử.
		assertThatThrownBy(() -> review.refund(admin, o.getId(), "lần 2"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("not_in_review"));
		assertThat(refunds.countByOrderId(o.getId())).isEqualTo(1);
		assertThat(balance(r.customer())).isEqualByComparingTo("100000");
		assertSingleAudit(o, "ORDER_REVIEW_REFUND", admin, "đối tác không có đơn", "amount=50.00");
	}

	@Test
	void retryIsAuditedOnce() throws Exception {
		Ready r = ready("100000");
		Order o = needsReview(r, link());
		Long admin = adminId();
		review.grantOneMoreAttempt(admin, o.getId(), " đối tác chưa có đơn ");
		assertThat(submission(o).getState()).isEqualTo(SubmissionState.QUEUED);
		assertThatThrownBy(() -> review.grantOneMoreAttempt(admin, o.getId(), "lần 2"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("not_in_review"));
		assertSingleAudit(o, "ORDER_REVIEW_RETRY", admin, "đối tác chưa có đơn", "attempts=1");
		submitWorker.runOnce(); // không để lại đơn chờ gửi cho test khác
	}

	@Test
	void reviewActionsOnMissingOrderAreNotFound() throws Exception {
		Long admin = adminId();
		for (org.assertj.core.api.ThrowableAssert.ThrowingCallable call : java.util.List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
				() -> review.refund(admin, 999999999L, "x"), () -> review.grantOneMoreAttempt(admin, 999999999L, "x"),
				() -> review.attach(admin, 999999999L, "1", "x"))) {
			assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
					e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
		}
	}
}
