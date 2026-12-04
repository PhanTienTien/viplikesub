package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertRepository;
import com.viplikesub.common.ApiException;

class CustomCommentsTest extends OrderIntegrationTest {

	@Autowired
	AlertRepository alertRepo;


	/** rate 2500 → 2,5đ × 1,3 = 3,25đ / bình luận; min 2, max 5. */
	private Ready cc(String funds) throws Exception {
		return ready(funds, "Custom Comments", "2500", 2, 5, false);
	}

	private Order placeCc(Ready r, String link, String comments, Long quantityFromClient, String note) {
		return orderService.place(r.customer().id(), r.pkg().getId(), link, quantityFromClient, note, comments);
	}

	private void assertFieldWithoutCharge(Ready r, Runnable run, String field) {
		BigDecimal before = balance(r.customer());
		assertThatThrownBy(run::run).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getFields()).containsKey(field));
		assertThat(balance(r.customer())).isEqualByComparingTo(before);
	}

	@Test
	void quantityEqualsNonEmptyLinesAndCommentsAreSent() throws Exception {
		Ready r = cc("1000");
		String link = link();
		Order o = placeCc(r, link, "  Hay quá!  \n\n\r\nCảm ơn shop\n   \nỦng hộ 👍\n", 999L, "GHI-CHU-RIENG");
		assertThat(o.getQuantity()).isEqualTo(3); // số khách gửi (999) bị bỏ qua
		assertThat(o.getComments()).isEqualTo("Hay quá!\nCảm ơn shop\nỦng hộ 👍");
		assertThat(o.getTotal()).isEqualByComparingTo("9.75"); // 3 × 3,25
		assertThat(balance(r.customer())).isEqualByComparingTo("990.25");

		submitWorker.runOnce();
		var req = FAKE.addRequests(link);
		assertThat(req).hasSize(1);
		assertThat(req.getFirst().keySet()).containsExactlyInAnyOrder("key", "action", "service", "link", "quantity",
				"comments");
		assertThat(req.getFirst()).containsEntry("quantity", "3")
				.containsEntry("comments", "Hay quá!\nCảm ơn shop\nỦng hộ 👍");
		assertThat(req.getFirst().values()).noneMatch(v -> v.contains("GHI-CHU-RIENG"));
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.PROCESSING);

		// Tin Telegram chỉ ghi số dòng bình luận, không chép nguyên văn.
		assertThat(alertRepo.findByCodeOrderByIdAsc(Alert.ORDER_NEW)).map(Alert::getMessage)
				.filteredOn(m -> m.startsWith("Đơn mới #" + o.getId() + " "))
				.singleElement().satisfies(m -> assertThat(m).contains("Bình luận: 3 dòng").doesNotContain("Cảm ơn shop"));
	}

	@Test
	void invalidCommentListsAreRejectedWithoutCharge() throws Exception {
		Ready r = cc("1000");
		assertFieldWithoutCharge(r, () -> placeCc(r, link(), null, 3L, null), "comments");
		assertFieldWithoutCharge(r, () -> placeCc(r, link(), " \n \n", 3L, null), "comments");
		assertFieldWithoutCharge(r, () -> placeCc(r, link(), "chỉ một dòng", 1L, null), "comments"); // < min 2
		assertFieldWithoutCharge(r, () -> placeCc(r, link(), "1\n2\n3\n4\n5\n6", 6L, null), "comments"); // > max 5
		assertFieldWithoutCharge(r, () -> placeCc(r, link(), "ok\n" + "x".repeat(501), 2L, null), "comments");
		// Biên hợp lệ: đúng 2 và 5 dòng, dòng đúng 500 ký tự.
		assertThat(placeCc(r, link(), "a\n" + "x".repeat(500), null, null).getQuantity()).isEqualTo(2);
		assertThat(placeCc(r, link(), "1\n2\n3\n4\n5", null, null).getQuantity()).isEqualTo(5);
	}

	@Test
	void defaultPackageRejectsCommentsAndNeverSendsThem() throws Exception {
		Ready r = ready("1000");
		assertFieldWithoutCharge(r, () -> orderService.place(r.customer().id(), r.pkg().getId(), link(), 1000L, null,
				"không được gửi"), "comments");
		String link = link();
		Order o = orderService.place(r.customer().id(), r.pkg().getId(), link, 1000L, null, "  \n ");
		submitWorker.runOnce();
		assertThat(FAKE.addRequests(link).getFirst()).doesNotContainKey("comments");
		assertThat(o.getComments()).isNull();
	}

	@Test
	void commentListParsing() {
		assertThat(CommentList.parse(null)).isEmpty();
		assertThat(CommentList.parse("a\r\nb\rc\n\n d ")).containsExactly("a", "b", "c", "d");
		assertThat(CommentList.join(CommentList.parse("x\n\ny"))).isEqualTo("x\ny");
	}

	@Test
	void customerApiShowsCustomCommentsAndQuotesByLines() throws Exception {
		Ready r = cc("1000");
		String token = login(r.customer().username(), r.customer().password());
		mvc.perform(auth(get("/api/services"), token))
				.andExpect(jsonPath("$[*].products[*].packages[?(@.id == %d)].customComments".formatted(r.pkg().getId()))
						.value(true));
		mvc.perform(json(auth(post("/api/orders/quote"), token),
				"{\"packageId\":%d,\"comments\":\"một\\nhai\\nba\"}".formatted(r.pkg().getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.quantity").value(3))
				.andExpect(jsonPath("$.total").value("9.75"));
		mvc.perform(json(auth(post("/api/orders"), token),
				"{\"packageId\":%d,\"link\":\"%s\",\"comments\":\"một\\nhai\"}".formatted(r.pkg().getId(), link())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.quantity").value(2))
				.andExpect(jsonPath("$.comments").value("một\nhai"));
	}
}
