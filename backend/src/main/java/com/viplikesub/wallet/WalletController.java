package com.viplikesub.wallet;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Money;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.settings.SettingsService;
import com.viplikesub.settings.SiteImageService;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.wallet.dto.WalletDtos.BalanceResponse;
import com.viplikesub.wallet.dto.WalletDtos.CashflowItem;
import com.viplikesub.wallet.dto.WalletDtos.CashflowTotalResponse;
import com.viplikesub.wallet.dto.WalletDtos.CreateTopupRequest;
import com.viplikesub.wallet.dto.WalletDtos.TopupInfoResponse;
import com.viplikesub.wallet.dto.WalletDtos.TopupResponse;
import com.viplikesub.wallet.dto.WalletDtos.TopupTotalResponse;
import com.viplikesub.wallet.dto.WalletDtos.TransactionResponse;
import com.viplikesub.wallet.dto.WalletDtos.WalletSummaryResponse;

import jakarta.validation.Valid;

@RestController
public class WalletController {

	private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "id");
	/** Lọc theo ngày giờ Việt Nam. */
	static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

	private final WalletService walletService;
	private final TopupService topupService;
	private final SettingsService settings;
	private final SiteImageService images;
	private final UserRepository users;

	public WalletController(WalletService walletService, TopupService topupService, SettingsService settings,
			SiteImageService images, UserRepository users) {
		this.walletService = walletService;
		this.topupService = topupService;
		this.settings = settings;
		this.images = images;
		this.users = users;
	}

	@GetMapping("/api/me/wallet")
	public BalanceResponse balance(@AuthenticationPrincipal AuthUser me) {
		return new BalanceResponse(Money.str(walletService.balance(me.id())));
	}

	@GetMapping("/api/me/wallet/summary")
	public WalletSummaryResponse summary(@AuthenticationPrincipal AuthUser me) {
		User u = users.findById(me.id()).orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản"));
		return new WalletSummaryResponse(u.getTier().name(), Money.str(topupService.approvedTotal(me.id(), null, null)),
				u.getTopupSenderName(), u.getTopupSenderBank());
	}

	@GetMapping("/api/me/wallet/transactions")
	public PageResponse<TransactionResponse> transactions(@AuthenticationPrincipal AuthUser me,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(walletService.history(me.id(), PageResponse.request(page, size, NEWEST)),
				TransactionResponse::of);
	}

	/** Dòng tiền: mọi biến động ví. from / to: ngày giờ Việt Nam, tính cả 2 đầu; type bỏ trống = mọi loại. */
	@GetMapping("/api/me/cashflow")
	public PageResponse<CashflowItem> cashflow(@AuthenticationPrincipal AuthUser me,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) TxType type,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		checkRange(from, to);
		return PageResponse.of(walletService.cashflow(me.id(), type, startUtc(from), endUtc(to),
				PageResponse.request(page, size, Sort.unsorted())), CashflowItem::of);
	}

	@GetMapping("/api/me/cashflow/total")
	public CashflowTotalResponse cashflowTotal(@AuthenticationPrincipal AuthUser me,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) TxType type) {
		checkRange(from, to);
		WalletTransactionRepository.CashflowTotals t = walletService.cashflowTotals(me.id(), type, startUtc(from),
				endUtc(to));
		return new CashflowTotalResponse(Money.str(t.credit()), Money.str(t.debit()));
	}

	@PostMapping("/api/me/topups")
	@ResponseStatus(HttpStatus.CREATED)
	public TopupResponse createTopup(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateTopupRequest req) {
		return TopupResponse.of(topupService.create(me.id(), req.amount(), req.senderName(), req.senderBank(),
				!Boolean.FALSE.equals(req.remember())));
	}

	/** from / to: ngày (giờ Việt Nam), tính cả 2 đầu; bỏ trống = không giới hạn. */
	@GetMapping("/api/me/topups")
	public PageResponse<TopupResponse> myTopups(@AuthenticationPrincipal AuthUser me,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		checkRange(from, to);
		return PageResponse.of(topupService.mine(me.id(), startUtc(from), endUtc(to),
				PageResponse.request(page, size, NEWEST)), TopupResponse::of);
	}

	@GetMapping("/api/me/topups/total")
	public TopupTotalResponse myTopupTotal(@AuthenticationPrincipal AuthUser me,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		checkRange(from, to);
		return new TopupTotalResponse(Money.str(topupService.approvedTotal(me.id(), startUtc(from), endUtc(to))));
	}

	@GetMapping("/api/topup-info")
	public TopupInfoResponse topupInfo() {
		SettingsService.BankInfo bank = settings.bankInfo();
		return new TopupInfoResponse(bank.bankName(), bank.accountNumber(), bank.accountName(),
				Money.str(settings.getDecimal(SettingsService.TOPUP_MIN)),
				Money.str(settings.getDecimal(SettingsService.TOPUP_MAX)),
				images.updatedAt(SiteImageService.TOPUP_QR).map(Times::iso).orElse(null), bank.notice());
	}

	/** Ảnh QR tài khoản nhận tiền (cần đăng nhập). Chưa có ảnh: 404. */
	@GetMapping("/api/topup-qr")
	public ResponseEntity<byte[]> topupQr() {
		SiteImageService.Image img = images.find(SiteImageService.TOPUP_QR)
				.orElseThrow(() -> ApiException.notFound("Chưa có ảnh QR"));
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(img.contentType()))
				.cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
				.header("X-Content-Type-Options", "nosniff").body(img.data());
	}

	private static void checkRange(LocalDate from, LocalDate to) {
		if (from != null && to != null && from.isAfter(to)) {
			throw ApiException.field("from", "Ngày bắt đầu phải trước ngày kết thúc");
		}
	}

	static LocalDateTime startUtc(LocalDate day) {
		return day == null ? null : day.atStartOfDay(VN).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
	}

	static LocalDateTime endUtc(LocalDate day) {
		return day == null ? null : startUtc(day.plusDays(1));
	}
}
