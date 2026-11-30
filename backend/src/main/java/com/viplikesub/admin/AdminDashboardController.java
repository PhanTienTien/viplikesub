package com.viplikesub.admin;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.common.Money;

@RestController
public class AdminDashboardController {

	private final DashboardService dashboard;

	public AdminDashboardController(DashboardService dashboard) {
		this.dashboard = dashboard;
	}

	public record DayResponse(String date, long orders, String revenue, String topups, String partnerCharge) {
	}

	public record DashboardResponse(String revenueToday, String revenue7d, long ordersToday, long needsReview,
			long pendingTopups, String partnerBalance, String partnerBalanceAt, long activePackages,
			long stoppedPackages, long pendingAlerts, List<DayResponse> days) {
	}

	@GetMapping("/api/admin/dashboard")
	public DashboardResponse get(@RequestParam(defaultValue = "14") int days) {
		DashboardService.Summary s = dashboard.summary(days);
		return new DashboardResponse(Money.str(s.revenueToday()), Money.str(s.revenue7d()), s.ordersToday(),
				s.needsReview(), s.pendingTopups(), s.partnerBalance(), s.partnerBalanceAt(), s.activePackages(),
				s.stoppedPackages(), s.pendingAlerts(),
				s.days().stream().map(d -> new DayResponse(d.date().toString(), d.orders(), Money.str(d.revenue()),
						Money.str(d.topups()), d.partnerCharge().stripTrailingZeros().toPlainString())).toList());
	}
}
