package com.viplikesub.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.CatalogIntegrationTest;
import com.viplikesub.alert.AlertRepository;
import com.viplikesub.audit.AuditLogRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.user.Tier;

/** Các biên mà kiểm tra đột biến chỉ ra là chưa được test chặt. */
class CatalogEdgeCasesTest extends CatalogIntegrationTest {

	@Autowired
	AlertRepository alerts;

	@Autowired
	AuditLogRepository auditLogs;

	private static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	private long alertCount(String code) {
		return alerts.findByCodeOrderByIdAsc(code).size();
	}

	@Test
	void removedCountIsExact() {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false), svc(b + 2, "Default", "35", 100, 1000, false)));
		var r = refreshWith(catalog(svc(b + 2, "Default", "35", 100, 1000, false)));
		assertThat(r.removedCount()).isEqualTo(1);
		assertThat(r.serviceCount()).isEqualTo(1);
	}

	@Test
	void unchangedRefreshRaisesNoPriceOrLimitAlerts() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		importOne(b + 1, "30");
		long up = alertCount("partner_price_up");
		long limits = alertCount("partner_limits_changed");
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		refreshWith(catalog(svc(b + 1, "Default", "30", 100, 1000, false))); // giảm giá vốn: không cảnh báo
		assertThat(alertCount("partner_price_up")).isEqualTo(up);
		assertThat(alertCount("partner_limits_changed")).isEqualTo(limits);
		refreshWith(catalog(svc(b + 1, "Default", "30", 100, 2000, false))); // chỉ max đổi
		assertThat(alertCount("partner_limits_changed")).isEqualTo(limits + 1);
	}

	@Test
	void tierPricesAndQuantitiesAreValidated() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 1000, false)));
		ServicePackage p = importOne(b + 1, "30");
		Long admin = adminId();
		Long id = p.getId();

		assertThatThrownBy(() -> packageAdmin.update(admin, id, new PackageAdminService.PackageUpdate("x", d("0.05"),
				100, 1000, 0, Map.of(Tier.AGENT, d("0")))))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("tierPrices.AGENT"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id, new PackageAdminService.PackageUpdate("x", d("0.05"),
				100, 1000, 0, Map.of(Tier.AGENT, d("0.000001")))))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("tierPrices.AGENT"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.05"), 500, 499, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("minQty"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.05"), 0, 1000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("minQty"));

		// Biên hợp lệ: min = max, đúng bằng giới hạn đối tác.
		assertThat(packageAdmin.update(admin, id, new PackageAdminService.PackageUpdate("x", d("0.05"), 100, 100, 0,
				Map.of())).getMaxQty()).isEqualTo(100);
		assertThat(packageAdmin.update(admin, id, new PackageAdminService.PackageUpdate("x", d("0.05"), 1000, 1000, 0,
				Map.of())).getMinQty()).isEqualTo(1000);
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("package", id.toString()).getLast().getPayload())
				.contains("before=").contains("after=").contains("min=1000");
	}

	@Test
	void importBoundaries() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "100", 10, 1000, false), svc(b + 2, "Default", "100", 10, 1000, false)));
		Long cat = category().getId();
		Long admin = adminId();

		var zero = importer.importServices(admin, List.of(String.valueOf(b + 1)), cat, d("0"), true);
		assertThat(zero.imported().getFirst().unitPrice()).isEqualTo("0.10");
		var max = importer.importServices(admin, List.of(String.valueOf(b + 2)), cat, d("500"), true);
		assertThat(max.imported().getFirst().unitPrice()).isEqualTo("0.60");
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("category", cat.toString()))
				.extracting("action").contains("CATALOG_IMPORT");

		List<String> tooMany = IntStream.range(0, ImportService.MAX_PER_IMPORT + 1).mapToObj(String::valueOf).toList();
		assertThatThrownBy(() -> importer.importServices(admin, tooMany, cat, null, false))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("serviceIds"));
		List<String> exactlyMax = IntStream.range(0, ImportService.MAX_PER_IMPORT).mapToObj(i -> "x" + i).toList();
		assertThat(importer.importServices(admin, exactlyMax, cat, null, false).skipped())
				.hasSize(ImportService.MAX_PER_IMPORT);
	}

	@Test
	void skippedOnlyImportWritesNoAudit() throws Exception {
		Long cat = category().getId();
		importer.importServices(adminId(), List.of("khong-ton-tai"), cat, null, false);
		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("category", cat.toString()))
				.extracting("action").doesNotContain("CATALOG_IMPORT");
	}
}
