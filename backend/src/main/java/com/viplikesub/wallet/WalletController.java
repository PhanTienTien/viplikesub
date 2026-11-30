package com.viplikesub.wallet;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.wallet.dto.WalletDtos.BalanceResponse;
import com.viplikesub.wallet.dto.WalletDtos.CreateTopupRequest;
import com.viplikesub.wallet.dto.WalletDtos.TopupInfoResponse;
import com.viplikesub.wallet.dto.WalletDtos.TopupResponse;
import com.viplikesub.wallet.dto.WalletDtos.TransactionResponse;

import jakarta.validation.Valid;

@RestController
public class WalletController {

	private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "id");

	private final WalletService walletService;
	private final TopupService topupService;
	private final SettingsService settings;

	public WalletController(WalletService walletService, TopupService topupService, SettingsService settings) {
		this.walletService = walletService;
		this.topupService = topupService;
		this.settings = settings;
	}

	@GetMapping("/api/me/wallet")
	public BalanceResponse balance(@AuthenticationPrincipal AuthUser me) {
		return new BalanceResponse(Money.str(walletService.balance(me.id())));
	}

	@GetMapping("/api/me/wallet/transactions")
	public PageResponse<TransactionResponse> transactions(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(walletService.history(me.id(), PageResponse.request(page, size, NEWEST)),
				TransactionResponse::of);
	}

	@PostMapping("/api/me/topups")
	@ResponseStatus(HttpStatus.CREATED)
	public TopupResponse createTopup(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateTopupRequest req) {
		return TopupResponse.of(topupService.create(me.id(), req.amount()));
	}

	@GetMapping("/api/me/topups")
	public PageResponse<TopupResponse> myTopups(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(topupService.mine(me.id(), PageResponse.request(page, size, NEWEST)),
				TopupResponse::of);
	}

	@GetMapping("/api/topup-info")
	public TopupInfoResponse topupInfo() {
		SettingsService.BankInfo bank = settings.bankInfo();
		return new TopupInfoResponse(bank.bankName(), bank.accountNumber(), bank.accountName(),
				Money.str(settings.getDecimal(SettingsService.TOPUP_MIN)),
				Money.str(settings.getDecimal(SettingsService.TOPUP_MAX)));
	}
}
