package com.viplikesub.admin;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.alert.Alert;
import com.viplikesub.alert.AlertService;
import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;

@RestController
@RequestMapping("/api/admin/alerts")
public class AdminAlertController {

	private final AlertService alerts;

	public AdminAlertController(AlertService alerts) {
		this.alerts = alerts;
	}

	public record AlertResponse(Long id, Alert.Level level, String code, String message, String createdAt,
			boolean sent) {
	}

	@GetMapping
	public PageResponse<AlertResponse> list(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "30") int size, @RequestParam(defaultValue = "ALL") AlertService.Kind kind) {
		return PageResponse.of(alerts.list(kind, PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id"))),
				a -> new AlertResponse(a.getId(), a.getLevel(), a.getCode(), a.getMessage(), Times.iso(a.getCreatedAt()),
						a.getSentAt() != null));
	}
}
