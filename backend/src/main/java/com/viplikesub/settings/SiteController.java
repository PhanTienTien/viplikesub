package com.viplikesub.settings;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Công khai (không cần đăng nhập): tên website + liên hệ cho chân trang và trang đăng nhập. */
@RestController
public class SiteController {

	private final SiteSettingsService site;

	public SiteController(SiteSettingsService site) {
		this.site = site;
	}

	@GetMapping("/api/site")
	public SiteSettingsService.PublicSite site() {
		return site.publicSite();
	}
}
