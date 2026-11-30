package com.viplikesub.partner.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.CatalogIntegrationTest;
import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertRepository;
import com.viplikesub.catalog.PackageAdminService;
import com.viplikesub.catalog.PackageStatus;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.user.Tier;

class CatalogRefreshTest extends CatalogIntegrationTest {

	@Autowired
	PartnerServiceRepository services;

	@Autowired
	AlertRepository alerts;

	private long alertCount(String code) {
		return alerts.findByCodeOrderByIdAsc(code).size();
	}

	private String lastAlert(String code) {
		var list = alerts.findByCodeOrderByIdAsc(code);
		return list.isEmpty() ? "" : list.getLast().getMessage();
	}

	@Test
	void okRefreshStoresSnapshot() {
		int b = freshBase();
		var r = refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false),
				svc(b + 2, "Custom Comments", "12.3456789", 10, 50, true)));
		assertThat(r.outcome()).isEqualTo(CatalogRun.Outcome.OK);
		assertThat(r.serviceCount()).isEqualTo(2);

		PartnerService s1 = services.findById(String.valueOf(b + 1)).orElseThrow();
		assertThat(s1.isPresent()).isTrue();
		assertThat(s1.getRate()).isEqualByComparingTo("35");
		assertThat(s1.getMinQty()).isEqualTo(100);
		PartnerService s2 = services.findById(String.valueOf(b + 2)).orElseThrow();
		assertThat(s2.isRefill()).isTrue();
		// Quá 6 số lẻ → làm tròn LÊN (giá vốn không bị ghi thấp hơn thực tế).
		assertThat(s2.getRate()).isEqualByComparingTo("12.345679");
	}

	@Test
	void failedOrEmptyRefreshChangesNothing() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		ServicePackage p = importOne(b + 1, "30");
		packageAdmin.activate(adminId(), p.getId());
		long presentBefore = services.countByPresentTrue();

		FAKE.respond("services", new Response(500, "down " + FakeSmm17.KEY, 0));
		var failed = refresh.refresh(CatalogRun.Trigger.MANUAL);
		assertThat(failed.outcome()).isEqualTo(CatalogRun.Outcome.FAILED);
		assertThat(failed.error()).doesNotContain(FakeSmm17.KEY);

		FAKE.services("[]");
		assertThat(refresh.refresh(CatalogRun.Trigger.MANUAL).outcome()).isEqualTo(CatalogRun.Outcome.EMPTY);

		FAKE.respond("services", Response.json("{\"error\":\"maintenance\"}"));
		assertThat(refresh.refresh(CatalogRun.Trigger.MANUAL).outcome()).isEqualTo(CatalogRun.Outcome.FAILED);

		assertThat(services.countByPresentTrue()).isEqualTo(presentBefore);
		assertThat(services.findById(String.valueOf(b + 1)).orElseThrow().isPresent()).isTrue();
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(lastAlert("catalog_refresh_failed")).doesNotContain(FakeSmm17.KEY);
	}

	@Test
	void removedServiceStopsActivePackageAndNeverReEnables() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false), svc(b + 2, "Default", "35", 100, 1000, false)));
		ServicePackage gone = importOne(b + 1, "30");
		ServicePackage kept = importOne(b + 2, "30");
		packageAdmin.activate(adminId(), gone.getId());
		packageAdmin.activate(adminId(), kept.getId());
		long critical = alerts.findAll().stream().filter(a -> a.getLevel() == Alert.Level.CRITICAL).count();

		var r = refreshWith(catalog(svc(b + 2, "Default", "35", 100, 1000, false)));
		assertThat(r.stoppedCount()).isGreaterThanOrEqualTo(1);
		assertThat(services.findById(String.valueOf(b + 1)).orElseThrow().isPresent()).isFalse();
		ServicePackage stopped = reload(gone);
		assertThat(stopped.getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(stopped.getStopReason()).isEqualTo(CatalogRefreshService.REASON_REMOVED);
		assertThat(reload(kept).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(alerts.findAll().stream().filter(a -> a.getLevel() == Alert.Level.CRITICAL).count())
				.isGreaterThan(critical);

		// Dịch vụ quay lại: gói vẫn ngừng, giá không đổi.
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false), svc(b + 2, "Default", "35", 100, 1000, false)));
		assertThat(reload(gone).getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(reload(gone).getUnitPrice()).isEqualByComparingTo("0.05");
	}

	@Test
	void costAboveLowestTierPriceStopsPackage() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		ServicePackage p = importOne(b + 1, "30"); // giá chung 0,05
		packageAdmin.update(adminId(), p.getId(), new PackageAdminService.PackageUpdate(p.getName(),
				new BigDecimal("0.05"), 100, 1000, 0, Map.of(Tier.AGENT, new BigDecimal("0.04"))));
		packageAdmin.activate(adminId(), p.getId());

		// 39 / 1000 = 0,039 < 0,04 → vẫn lãi: chỉ cảnh báo tăng giá.
		long priceUp = alertCount("partner_price_up");
		refreshWith(catalog(svc(b + 1, "Default", "39", 100, 1000, false)));
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(alertCount("partner_price_up")).isEqualTo(priceUp + 1);
		assertThat(reload(p).getUnitPrice()).isEqualByComparingTo("0.05");

		// 45 / 1000 = 0,045 > giá đại lý 0,04 (dù < giá chung 0,05) → ngừng bán.
		refreshWith(catalog(svc(b + 1, "Default", "45", 100, 1000, false)));
		ServicePackage s = reload(p);
		assertThat(s.getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(s.getStopReason()).startsWith(CatalogRefreshService.REASON_COST);
		assertThat(s.getUnitPrice()).isEqualByComparingTo("0.05");
	}

	@Test
	void costEqualToPriceOnlyWarns() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		ServicePackage p = importOne(b + 1, "30");
		packageAdmin.activate(adminId(), p.getId());
		long noMargin = alertCount("package_no_margin");
		refreshWith(catalog(svc(b + 1, "Default", "50", 100, 1000, false))); // 0,05 = giá bán
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(alertCount("package_no_margin")).isEqualTo(noMargin + 1);
	}

	@Test
	void typeChangeToPackageStopsAndHiddenPackagesAreAlsoChecked() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		ServicePackage hidden = importOne(b + 1, "30");
		refreshWith(catalog(svc(b + 1, "Package", "35", 100, 1000, false)));
		ServicePackage s = reload(hidden);
		assertThat(s.getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertThat(s.getStopReason()).isEqualTo(CatalogRefreshService.REASON_TYPE);
	}

	@Test
	void limitChangeWarns() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		importOne(b + 1, "30");
		long before = alertCount("partner_limits_changed");
		refreshWith(catalog(svc(b + 1, "Default", "35", 200, 1000, false)));
		assertThat(alertCount("partner_limits_changed")).isEqualTo(before + 1);
	}
}
