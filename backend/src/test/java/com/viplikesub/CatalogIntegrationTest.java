package com.viplikesub;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.catalog.CatalogAdminService;
import com.viplikesub.catalog.ImportService;
import com.viplikesub.catalog.PackageAdminService;
import com.viplikesub.catalog.ServicePackage;
import com.viplikesub.catalog.ServicePackageRepository;
import com.viplikesub.catalog.WebCategory;
import com.viplikesub.partner.snapshot.CatalogRefreshService;
import com.viplikesub.partner.snapshot.CatalogRun;

/** Tiện ích dựng danh mục: mỗi test dùng dải mã dịch vụ riêng để không đụng dữ liệu test khác. */
public abstract class CatalogIntegrationTest extends IntegrationTest {

	private static final AtomicInteger RANGE = new AtomicInteger(10);

	@Autowired
	protected CatalogRefreshService refresh;

	@Autowired
	protected ImportService importer;

	@Autowired
	protected PackageAdminService packageAdmin;

	@Autowired
	protected CatalogAdminService catalogAdmin;

	@Autowired
	protected ServicePackageRepository packages;

	/** Mã dịch vụ gốc riêng cho test hiện tại, ví dụ 2_010_000. */
	protected static int freshBase() {
		return 2_000_000 + RANGE.incrementAndGet() * 1000;
	}

	protected static String svc(int id, String type, String rate, long min, long max, boolean refill) {
		return """
				{"service":%d,"name":"Dịch vụ %d","type":"%s","category":"Nhóm test","rate":"%s","min":"%d","max":"%d","refill":%s}"""
				.formatted(id, id, type, rate, min, max, refill);
	}

	protected static String catalog(String... services) {
		return "[" + String.join(",", services) + "]";
	}

	protected CatalogRefreshService.Result refreshWith(String json) {
		FAKE.services(json);
		return refresh.refresh(CatalogRun.Trigger.MANUAL);
	}

	protected WebCategory category() throws Exception {
		return catalogAdmin.createCategory(adminId(), "Facebook", "Danh mục " + uniqueName(), 0, true);
	}

	protected ServicePackage importOne(int serviceId, String marginPercent) throws Exception {
		ImportService.Result r = importer.importServices(adminId(), List.of(String.valueOf(serviceId)),
				category().getId(), new BigDecimal(marginPercent), false);
		if (r.imported().size() != 1) {
			throw new AssertionError("Không nhập được " + serviceId + ": " + r.skipped());
		}
		return packages.findById(r.imported().getFirst().packageId()).orElseThrow();
	}

	protected ServicePackage reload(ServicePackage p) {
		return packages.findById(p.getId()).orElseThrow();
	}
}
