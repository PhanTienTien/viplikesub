package com.viplikesub.catalog;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.CatalogIntegrationTest;
import com.viplikesub.settings.SiteSettingsService.FavoriteRule;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletService;

class FavoriteTest extends CatalogIntegrationTest {

	@Autowired
	WalletService wallet;

	/** Khách mới, ví có sẵn số tiền cho trước (mặc định 3 gói miễn phí + 50.000đ / gói). */
	private Account customerWith(String funds) throws Exception {
		Account a = register();
		if (new BigDecimal(funds).signum() != 0) {
			wallet.apply(a.id(), TxType.ADMIN_CREDIT, new BigDecimal(funds), "nạp test", null, null, null);
		}
		return a;
	}

	private ServicePackage activePackage(int serviceId) throws Exception {
		ServicePackage p = importOne(serviceId, "30");
		packageAdmin.activate(adminId(), p.getId());
		return p;
	}

	@Test
	void addIsIdempotentRemoveWorksAndListIsPerUser() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false), svc(b + 2, "Default", "35", 100, 5000, false)));
		ServicePackage p1 = activePackage(b + 1);
		ServicePackage p2 = activePackage(b + 2);
		Account a = customerWith("500000");
		Account other = customerWith("500000");

		mvc.perform(auth(get("/api/me/favorites"), a.token())).andExpect(status().isOk())
				.andExpect(jsonPath("$.packageIds", Matchers.empty()))
				.andExpect(jsonPath("$.limit").value(13)) // 3 miễn phí + 500.000 / 50.000
				.andExpect(jsonPath("$.freeSlots").value(3))
				.andExpect(jsonPath("$.amountPerSlot").value("50000"));
		mvc.perform(auth(put("/api/me/favorites/" + p1.getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(put("/api/me/favorites/" + p1.getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(put("/api/me/favorites/" + p2.getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(get("/api/me/favorites"), a.token()))
				.andExpect(jsonPath("$.packageIds", Matchers.contains(p1.getId().intValue(), p2.getId().intValue())));

		// Khách khác không thấy, không xoá được của người khác.
		mvc.perform(auth(get("/api/me/favorites"), other.token())).andExpect(jsonPath("$.packageIds", Matchers.empty()));
		mvc.perform(auth(delete("/api/me/favorites/" + p1.getId()), other.token())).andExpect(status().isNoContent());
		mvc.perform(auth(get("/api/me/favorites"), a.token())).andExpect(jsonPath("$.packageIds", Matchers.hasSize(2)));

		mvc.perform(auth(delete("/api/me/favorites/" + p1.getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(delete("/api/me/favorites/" + p1.getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(get("/api/me/favorites"), a.token()))
				.andExpect(jsonPath("$.packageIds", Matchers.contains(p2.getId().intValue())));
	}

	@Test
	void onlyVisiblePackagesCanBeFavorited() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		ServicePackage hidden = importOne(b + 1, "30"); // mới nhập = đang ẩn
		Account a = customerWith("100000");

		mvc.perform(auth(put("/api/me/favorites/" + hidden.getId()), a.token())).andExpect(status().isNotFound());
		mvc.perform(auth(put("/api/me/favorites/999999999"), a.token())).andExpect(status().isNotFound());
		mvc.perform(put("/api/me/favorites/" + hidden.getId())).andExpect(status().isUnauthorized());

		// Đã đánh sao rồi gói bị ẩn: vẫn giữ trong danh sách (trang khách tự lọc), không lỗi.
		packageAdmin.activate(adminId(), hidden.getId());
		mvc.perform(auth(put("/api/me/favorites/" + hidden.getId()), a.token())).andExpect(status().isNoContent());
		packageAdmin.hide(adminId(), hidden.getId());
		mvc.perform(auth(get("/api/me/favorites"), a.token()))
				.andExpect(jsonPath("$.packageIds", Matchers.contains(hidden.getId().intValue())));
	}

	@Test
	void limitFollowsWalletBalanceAndKeepsExistingWhenBalanceDrops() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false), svc(b + 2, "Default", "35", 100, 5000, false),
				svc(b + 3, "Default", "35", 100, 5000, false), svc(b + 4, "Default", "35", 100, 5000, false),
				svc(b + 5, "Default", "35", 100, 5000, false)));
		ServicePackage[] p = new ServicePackage[6];
		for (int i = 1; i <= 5; i++) {
			p[i] = activePackage(b + i);
		}

		// Ví trống: 3 gói miễn phí; gói thứ 4 bị chặn, gọi lại gói đã có vẫn được.
		Account a = customerWith("0");
		for (int i = 1; i <= 3; i++) {
			mvc.perform(auth(put("/api/me/favorites/" + p[i].getId()), a.token())).andExpect(status().isNoContent());
		}
		mvc.perform(auth(put("/api/me/favorites/" + p[3].getId()), a.token())).andExpect(status().isNoContent());
		mvc.perform(auth(put("/api/me/favorites/" + p[4].getId()), a.token())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("favorites_full"))
				.andExpect(jsonPath("$.message").value(Matchers.containsString("tối đa 3 gói")))
				.andExpect(jsonPath("$.message").value(Matchers.containsString("Mỗi 50.000đ")));

		// Nạp 50.000đ → 4 gói.
		wallet.apply(a.id(), TxType.ADMIN_CREDIT, new BigDecimal("50000"), "nạp test", null, null, null);
		mvc.perform(auth(put("/api/me/favorites/" + p[4].getId()), a.token())).andExpect(status().isNoContent());

		// Tiêu hết tiền: 4 gói cũ vẫn giữ, giới hạn về 3, không thêm được gói mới.
		wallet.apply(a.id(), TxType.ADMIN_DEBIT, new BigDecimal("-50000"), "trừ test", null, null, null);
		mvc.perform(auth(get("/api/me/favorites"), a.token())).andExpect(jsonPath("$.packageIds", Matchers.hasSize(4)))
				.andExpect(jsonPath("$.limit").value(3));
		mvc.perform(auth(put("/api/me/favorites/" + p[5].getId()), a.token())).andExpect(status().isBadRequest());
		// Bỏ bớt thì vẫn được.
		mvc.perform(auth(delete("/api/me/favorites/" + p[1].getId()), a.token())).andExpect(status().isNoContent());
	}

	@Test
	void limitFormula() {
		FavoriteRule rule = new FavoriteRule(new BigDecimal("50000"), 0);
		assertThat(FavoriteService.limit(rule, new BigDecimal("500000"))).isEqualTo(10);
		assertThat(FavoriteService.limit(rule, new BigDecimal("549999.99"))).isEqualTo(10);
		assertThat(FavoriteService.limit(rule, new BigDecimal("49999.99"))).isZero();
		assertThat(FavoriteService.limit(rule, BigDecimal.ZERO)).isZero();
		assertThat(FavoriteService.limit(rule, new BigDecimal("-10"))).isZero();
		assertThat(FavoriteService.limit(new FavoriteRule(new BigDecimal("50000"), 2), new BigDecimal("120000"))).isEqualTo(4);
		assertThat(FavoriteService.limit(new FavoriteRule(new BigDecimal("50000"), 3), BigDecimal.ZERO)).isEqualTo(3);
		assertThat(FavoriteService.limit(rule, new BigDecimal("999999999999"))).isEqualTo(500); // trần
		assertThat(FavoriteService.limit(new FavoriteRule(new BigDecimal("1"), 500), new BigDecimal("10"))).isEqualTo(500);
		assertThat(FavoriteService.vnd(new BigDecimal("50000"))).isEqualTo("50.000đ");
	}
}
