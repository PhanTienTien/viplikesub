package com.viplikesub.admin;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.alert.AlertRepository;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.common.Times;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;
import com.viplikesub.partner.PartnerStatusService;
import com.viplikesub.wallet.TopupRequestRepository;
import com.viplikesub.wallet.TopupStatus;
import com.viplikesub.wallet.TxType;
import com.viplikesub.wallet.WalletTransactionRepository;

/**
 * Số liệu cho trang Tổng quan. Ngày tính theo giờ Việt Nam (UTC+7). Doanh thu = tiền khách trả cho đơn trừ tiền đã hoàn
 * (theo sổ cái, tính vào ngày phát sinh của từng dòng).
 */
@Service
public class DashboardService {

	public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
	static final int MAX_DAYS = 90;

	private final WalletTransactionRepository ledger;
	private final OrderRepository orders;
	private final TopupRequestRepository topups;
	private final ServicePackageRepository packages;
	private final AlertRepository alerts;
	private final PartnerStatusService partner;

	public DashboardService(WalletTransactionRepository ledger, OrderRepository orders, TopupRequestRepository topups,
			ServicePackageRepository packages, AlertRepository alerts, PartnerStatusService partner) {
		this.ledger = ledger;
		this.orders = orders;
		this.topups = topups;
		this.packages = packages;
		this.alerts = alerts;
		this.partner = partner;
	}

	public record Day(LocalDate date, long orders, BigDecimal revenue, BigDecimal topups, BigDecimal partnerCharge) {
	}

	public record Summary(BigDecimal revenueToday, BigDecimal revenue7d, long ordersToday, long needsReview,
			long pendingTopups, String partnerBalance, String partnerBalanceAt, long activePackages,
			long stoppedPackages, long pendingAlerts, List<Day> days) {
	}

	/** Mốc UTC của 0 giờ ngày {@code date} theo giờ Việt Nam. */
	static LocalDateTime startOfVnDay(LocalDate date) {
		return date.atStartOfDay(VN).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
	}

	static LocalDate vnDate(LocalDateTime utc) {
		return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(VN).toLocalDate();
	}

	@Transactional(readOnly = true)
	public Summary summary(int requestedDays) {
		int days = Math.clamp(requestedDays, 1, MAX_DAYS);
		LocalDate today = vnDate(Times.now());
		LocalDate first = today.minusDays(days - 1L);
		LocalDateTime from = startOfVnDay(first);

		Map<LocalDate, long[]> orderCount = new LinkedHashMap<>();
		Map<LocalDate, BigDecimal[]> money = new LinkedHashMap<>(); // [revenue, topups, partnerCharge]
		for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
			orderCount.put(d, new long[1]);
			money.put(d, new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
		}

		for (Object[] row : ledger.movementsSince(from)) {
			TxType type = (TxType) row[0];
			BigDecimal amount = (BigDecimal) row[1];
			BigDecimal[] m = money.get(vnDate((LocalDateTime) row[2]));
			if (m == null) {
				continue;
			}
			switch (type) {
				// ORDER_DEBIT âm, REFUND dương: doanh thu = −(trừ đơn + hoàn).
				case ORDER_DEBIT, REFUND -> m[0] = m[0].subtract(amount);
				case TOPUP -> m[1] = m[1].add(amount);
				default -> {
				}
			}
		}
		for (Object[] row : orders.createdSince(from)) {
			LocalDate d = vnDate((LocalDateTime) row[0]);
			long[] c = orderCount.get(d);
			if (c != null) {
				c[0]++;
				if (row[1] != null) {
					BigDecimal[] m = money.get(d);
					m[2] = m[2].add((BigDecimal) row[1]);
				}
			}
		}

		List<Day> list = new ArrayList<>();
		orderCount.forEach((d, c) -> {
			BigDecimal[] m = money.get(d);
			list.add(new Day(d, c[0], m[0], m[1], m[2]));
		});
		BigDecimal revenue7d = list.stream().filter(d -> !d.date().isBefore(today.minusDays(6)))
				.map(Day::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
		Day todayRow = list.getLast();

		var balance = partner.lastBalance();
		return new Summary(todayRow.revenue(), revenue7d, todayRow.orders(),
				orders.countByStatus(OrderStatus.NEEDS_REVIEW), topups.countByStatus(TopupStatus.PENDING),
				balance == null ? null : balance.balance().toPlainString(),
				balance == null ? null : Times.iso(balance.measuredAt()),
				packages.countByStatus(PackageStatus.ACTIVE), packages.countByStatus(PackageStatus.STOPPED),
				alerts.countPending(), list);
	}
}
