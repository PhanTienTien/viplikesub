package com.viplikesub.admin;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.partner.fx.ExchangeRateService;
import com.viplikesub.partner.fx.PartnerTopup;
import com.viplikesub.partner.fx.PartnerTopupService;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

/** Các lần nạp tiền vào smm17 (đường dẫn /api/admin/** chỉ cho ADMIN). Chỉ thêm, không sửa, không xoá. */
@RestController
@RequestMapping("/api/admin/partner/topups")
public class AdminPartnerTopupController {

	private final PartnerTopupService topups;
	private final ExchangeRateService rates;
	private final UserRepository users;

	public AdminPartnerTopupController(PartnerTopupService topups, ExchangeRateService rates, UserRepository users) {
		this.topups = topups;
		this.rates = rates;
		this.users = users;
	}

	public record TopupRequest(BigDecimal vndAmount, BigDecimal usdAmount, String note) {
	}

	public record TopupRow(Long id, String vndAmount, String usdAmount, String rate, String note, String createdBy,
			String createdAt) {
	}

	public record RecordResponse(TopupRow topup, String deviationPercent, int stoppedPackages,
			ExchangeRateService.View exchangeRate) {
	}

	@GetMapping
	public PageResponse<TopupRow> list(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		Page<PartnerTopup> p = topups.list(PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id")));
		Map<Long, String> names = new HashMap<>();
		users.findAllById(p.getContent().stream().map(PartnerTopup::getCreatedBy).distinct().toList())
				.forEach(u -> names.put(u.getId(), u.getUsername()));
		return PageResponse.of(p, t -> row(t, names.get(t.getCreatedBy())));
	}

	@PostMapping
	public RecordResponse record(@AuthenticationPrincipal AuthUser me, @RequestBody TopupRequest req) {
		PartnerTopupService.Recorded r = topups.record(me.id(), req.vndAmount(), req.usdAmount(), req.note());
		String name = users.findById(me.id()).map(User::getUsername).orElse(null);
		return new RecordResponse(row(r.topup(), name),
				r.deviationPercent() == null ? null : r.deviationPercent().toPlainString(), r.stoppedPackages(),
				rates.view());
	}

	private static TopupRow row(PartnerTopup t, String createdBy) {
		return new TopupRow(t.getId(), plain(t.getVndAmount()), plain(t.getUsdAmount()), plain(t.getRate()),
				t.getNote(), createdBy, Times.iso(t.getCreatedAt()));
	}

	private static String plain(BigDecimal v) {
		return v.stripTrailingZeros().toPlainString();
	}
}
