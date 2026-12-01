package com.viplikesub.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.viplikesub.CatalogIntegrationTest;
import com.viplikesub.audit.AuditLogRepository;
import com.viplikesub.common.ApiException;
import com.viplikesub.user.Tier;

class ImportAndPackageTest extends CatalogIntegrationTest {

	@Autowired
	AuditLogRepository auditLogs;

	@Autowired
	ProductRepository products;

	private static BigDecimal d(String s) {
		return new BigDecimal(s);
	}

	private static void assertBadRequest(Runnable r, String code) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(ApiException.class, e -> {
			assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
			assertThat(e.getCode()).isEqualTo(code);
		});
	}

	@Test
	void importCreatesHiddenProductAndPackagePerService() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, true), svc(b + 2, "Custom Comments", "2500", 10, 100, false),
				svc(b + 3, "Package", "9000", 1, 1, false), svc(b + 4, "Special", "10", 1, 10, false)));
		Long cat = category().getId();

		ImportService.Result r = importer.importServices(adminId(),
				List.of(String.valueOf(b + 1), String.valueOf(b + 2), String.valueOf(b + 3), String.valueOf(b + 4),
						"khong-co"),
				cat, null, false);

		assertThat(r.imported()).extracting(ImportService.Imported::serviceId)
				.containsExactly(String.valueOf(b + 1), String.valueOf(b + 2));
		assertThat(r.skipped()).extracting(ImportService.Skipped::serviceId)
				.containsExactly(String.valueOf(b + 3), String.valueOf(b + 4), "khong-co");

		ServicePackage like = packages.findById(r.imported().get(0).packageId()).orElseThrow();
		assertThat(like.getStatus()).isEqualTo(PackageStatus.HIDDEN);
		assertThat(like.getUnitPrice()).isEqualByComparingTo("0.05"); // lãi mặc định 30%
		assertThat(like.getMinQty()).isEqualTo(100);
		assertThat(like.getMaxQty()).isEqualTo(5000);
		assertThat(like.isRefillEnabled()).isTrue();
		assertThat(like.getName()).isEqualTo("Dịch vụ " + (b + 1));
		assertThat(products.findById(like.getProductId()).orElseThrow().getCategoryId()).isEqualTo(cat);

		ServicePackage comments = packages.findById(r.imported().get(1).packageId()).orElseThrow();
		assertThat(comments.getPartnerType()).isEqualTo("Custom Comments");
		assertThat(comments.getUnitPrice()).isEqualByComparingTo("3.25");
	}

	@Test
	void duplicatesAreSkippedUnlessAllowed() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		importOne(b + 1, "30");
		Long cat = category().getId();
		var again = importer.importServices(adminId(), List.of(String.valueOf(b + 1)), cat, d("50"), false);
		assertThat(again.imported()).isEmpty();
		assertThat(again.skipped().getFirst().reason()).isEqualTo("Đã nhập trước đó");

		var forced = importer.importServices(adminId(), List.of(String.valueOf(b + 1)), cat, d("50"), true);
		assertThat(forced.imported()).hasSize(1);
		assertThat(forced.imported().getFirst().unitPrice()).isEqualTo("0.06"); // 0,0525 → 0,06
	}

	@Test
	void manualSellPriceOverridesMarginAndIsAudited() throws Exception {
		int b = freshBase();
		// rate 35 → giá vốn 0,035 / lượt
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false), svc(b + 2, "Default", "35", 100, 5000, false),
				svc(b + 3, "Default", "35", 100, 5000, false), svc(b + 4, "Default", "35", 100, 5000, false)));
		Long cat = category().getId();
		String s1 = String.valueOf(b + 1), s2 = String.valueOf(b + 2), s3 = String.valueOf(b + 3), s4 = String.valueOf(b + 4);

		var r = importer.importServices(adminId(), List.of(s1, s2, s3, s4), cat, null, false,
				Map.of(s1, d("0.0800"), s3, d("0.0349"), s4, d("0.035")));

		assertThat(r.imported()).extracting(ImportService.Imported::serviceId).containsExactly(s1, s2, s4);
		assertThat(r.imported().get(0).unitPrice()).isEqualTo("0.08"); // giá sửa tay
		assertThat(r.imported().get(1).unitPrice()).isEqualTo("0.05"); // không sửa → theo % lãi
		assertThat(r.imported().get(2).unitPrice()).isEqualTo("0.035"); // bằng giá vốn vẫn nhập (bật bán sẽ chặn)
		assertThat(r.skipped()).singleElement().satisfies(sk -> {
			assertThat(sk.serviceId()).isEqualTo(s3);
			assertThat(sk.reason()).isEqualTo("Giá bán thấp hơn giá vốn");
		});
		assertThat(packages.findById(r.imported().getFirst().packageId()).orElseThrow().getUnitPrice())
				.isEqualByComparingTo("0.08");
		assertThat(auditLogs.findAll()).anySatisfy(a -> assertThat(a.getPayload())
				.contains("manualPrices=" + s1 + ":0.08," + s4 + ":0.035").doesNotContain(s3 + ":"));
	}

	@Test
	void manualSellPriceIsValidated() throws Exception {
		Long cat = category().getId();
		Long admin = adminId();
		for (String bad : List.of("0", "-1", "0.00001")) {
			assertThatThrownBy(() -> importer.importServices(admin, List.of("1"), cat, null, false, Map.of("1", d(bad))))
					.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("unitPrices"));
		}
	}

	@Test
	void removedServicesCannotBeImported() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false), svc(b + 2, "Default", "35", 100, 5000, false)));
		refreshWith(catalog(svc(b + 2, "Default", "35", 100, 5000, false)));
		var r = importer.importServices(adminId(), List.of(String.valueOf(b + 1)), category().getId(), null, false);
		assertThat(r.imported()).isEmpty();
		assertThat(r.skipped().getFirst().reason()).isEqualTo("Đối tác đã gỡ dịch vụ");
	}

	@Test
	void importValidatesInput() throws Exception {
		Long cat = category().getId();
		Long admin = adminId();
		assertThatThrownBy(() -> importer.importServices(admin, List.of(), cat, null, false))
				.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> importer.importServices(admin, List.of("1"), cat, d("501"), false))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("marginPercent"));
		assertThatThrownBy(() -> importer.importServices(admin, List.of("1"), cat, d("-1"), false))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("marginPercent"));
		assertThatThrownBy(() -> importer.importServices(admin, List.of("1"), 999_999L, null, false))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("categoryId"));
	}

	@Test
	void activationRequiresProfitAtEveryTierAndPresentService() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		ServicePackage p = importOne(b + 1, "30");
		Long admin = adminId();

		packageAdmin.update(admin, p.getId(), new PackageAdminService.PackageUpdate(p.getName(), d("0.05"), 100, 5000,
				0, Map.of(Tier.AGENT, d("0.035"))));
		assertBadRequest(() -> packageAdmin.activate(admin, p.getId()), "no_margin"); // 0,035 = giá vốn

		packageAdmin.update(admin, p.getId(), new PackageAdminService.PackageUpdate(p.getName(), d("0.05"), 100, 5000,
				0, Map.of(Tier.AGENT, d("0.04"))));
		assertThat(packageAdmin.activate(admin, p.getId()).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(reload(p).priceFor(Tier.AGENT)).isEqualByComparingTo("0.04");
		assertThat(reload(p).priceFor(Tier.REGULAR)).isEqualByComparingTo("0.05");

		assertThat(packageAdmin.hide(admin, p.getId()).getStatus()).isEqualTo(PackageStatus.HIDDEN);
		refreshWith(catalog(svc(b + 2, "Default", "35", 100, 5000, false)));
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);
		assertBadRequest(() -> packageAdmin.activate(admin, p.getId()), "partner_removed");

		assertThat(auditLogs.findByTargetTypeAndTargetIdOrderByIdAsc("package", p.getId().toString()))
				.extracting("action")
				.containsExactly("PACKAGE_UPDATE", "PACKAGE_UPDATE", "PACKAGE_ACTIVATE", "PACKAGE_HIDE");
	}

	@Test
	void stoppedPackageCanBeReactivatedOnlyManuallyAfterFix() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		ServicePackage p = importOne(b + 1, "30");
		Long admin = adminId();
		packageAdmin.activate(admin, p.getId());
		refreshWith(catalog(svc(b + 1, "Default", "60", 100, 5000, false))); // 0,06 > 0,05
		assertThat(reload(p).getStatus()).isEqualTo(PackageStatus.STOPPED);

		assertBadRequest(() -> packageAdmin.activate(admin, p.getId()), "no_margin");
		packageAdmin.update(admin, p.getId(), new PackageAdminService.PackageUpdate(p.getName(), d("0.08"), 100, 5000,
				0, Map.of()));
		assertThat(packageAdmin.activate(admin, p.getId()).getStatus()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(reload(p).getStopReason()).isNull();
	}

	@Test
	void updateValidation() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		ServicePackage p = importOne(b + 1, "30");
		Long admin = adminId();
		Long id = p.getId();

		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.05"), 50, 5000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("minQty"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.05"), 100, 5001, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("minQty"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.00001"), 100, 5000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("unitPrice"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0"), 100, 5000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("unitPrice"));
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate(" ", d("0.05"), 100, 5000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("name"));

		packageAdmin.activate(admin, id);
		assertThatThrownBy(() -> packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("x", d("0.035"), 100, 5000, 0, Map.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getFields()).containsKey("unitPrice"));

		ServicePackage ok = packageAdmin.update(admin, id,
				new PackageAdminService.PackageUpdate("Tên mới", d("0.0525"), 200, 4000, 3, Map.of()));
		assertThat(ok.getUnitPrice()).isEqualByComparingTo("0.0525");
		assertThat(ok.getMinQty()).isEqualTo(200);
		assertThat(ok.getSortOrder()).isEqualTo(3);
	}

	@Test
	void categoryInUseCannotBeDeleted() throws Exception {
		int b = freshBase();
		refreshWith(catalog(svc(b + 1, "Default", "35", 100, 5000, false)));
		ServicePackage p = importOne(b + 1, "30");
		Long cat = products.findById(p.getProductId()).orElseThrow().getCategoryId();
		assertThatThrownBy(() -> catalogAdmin.deleteCategory(adminId(), cat))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
		Long empty = category().getId();
		catalogAdmin.deleteCategory(adminId(), empty);
	}
}
