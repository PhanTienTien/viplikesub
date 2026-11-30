package com.viplikesub.admin;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.common.PageResponse;
import com.viplikesub.common.Times;
import com.viplikesub.refill.RefillRequest;
import com.viplikesub.refill.RefillRequestRepository;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

/** Danh sách yêu cầu bảo hành (chỉ đọc). */
@RestController
@RequestMapping("/api/admin/refills")
public class AdminRefillController {

	private final RefillRequestRepository refills;
	private final UserRepository users;

	public AdminRefillController(RefillRequestRepository refills, UserRepository users) {
		this.refills = refills;
		this.users = users;
	}

	public record RefillResponse(Long id, Long orderId, Long userId, String username, RefillRequest.State state,
			String partnerRefillId, String partnerStatus, String error, String createdAt, String lastSyncedAt) {
	}

	@GetMapping
	public PageResponse<RefillResponse> list(@RequestParam(required = false) RefillRequest.State state,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		var p = refills.search(state, PageResponse.request(page, size, Sort.by(Sort.Direction.DESC, "id")));
		var names = users.findAllById(p.getContent().stream().map(RefillRequest::getUserId).distinct().toList())
				.stream().collect(java.util.stream.Collectors.toMap(User::getId, User::getUsername));
		return PageResponse.of(p, r -> new RefillResponse(r.getId(), r.getOrderId(), r.getUserId(),
				names.get(r.getUserId()), r.getState(), r.getPartnerRefillId(), r.getPartnerStatus(), r.getError(),
				Times.iso(r.getCreatedAt()), Times.iso(r.getLastSyncedAt())));
	}
}
