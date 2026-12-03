package com.viplikesub.support;

import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;
import com.viplikesub.order.Order;
import com.viplikesub.order.OrderRepository;
import com.viplikesub.order.OrderStatus;

/** Yêu cầu xem xét đơn. Không gọi mạng, không đụng ví, không đổi trạng thái đơn. */
@Service
public class SupportService {

	public static final int MAX_TEXT = 500;

	private final SupportRequestRepository requests;
	private final OrderRepository orders;
	private final AuditService audit;

	public SupportService(SupportRequestRepository requests, OrderRepository orders, AuditService audit) {
		this.requests = requests;
		this.orders = orders;
		this.audit = audit;
	}

	@Transactional
	public SupportRequest create(Long userId, Long orderId, String rawMessage) {
		String message = text(rawMessage, "message", "Vui lòng nhập nội dung cần hỗ trợ");
		Order o = orders.findByIdAndUserId(orderId, userId)
				.orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn"));
		if (o.getStatus() == OrderStatus.COMPLETED) {
			throw ApiException.conflict("order_completed", "Đơn đã hoàn thành, không cần gửi yêu cầu");
		}
		try {
			// Ràng buộc unique open_order_id chặn gửi trùng, kể cả khi bấm đồng thời.
			return requests.saveAndFlush(new SupportRequest(orderId, userId, message, Times.now()));
		} catch (DataIntegrityViolationException e) {
			throw ApiException.conflict("already_open", "Đơn này đã có yêu cầu đang chờ xử lý");
		}
	}

	@Transactional
	public SupportRequest resolve(Long adminId, Long id, String rawReply) {
		String reply = text(rawReply, "reply", "Vui lòng nhập nội dung trả lời");
		if (reply.toLowerCase(Locale.ROOT).contains("smm17")) {
			throw ApiException.field("reply", "Khách đọc được nội dung này: không nêu tên đối tác");
		}
		SupportRequest r = requests.lockById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu"));
		if (r.getState() != SupportRequest.State.OPEN) {
			throw ApiException.conflict("already_resolved", "Yêu cầu đã được xử lý trước đó");
		}
		r.resolve(adminId, reply, Times.now());
		audit.record(adminId, "SUPPORT_RESOLVE", "support_request", id, reply, "orderId=" + r.getOrderId());
		return r;
	}

	private static String text(String raw, String field, String emptyMessage) {
		String s = raw == null ? "" : raw.trim();
		if (s.isEmpty()) {
			throw ApiException.field(field, emptyMessage);
		}
		if (s.length() > MAX_TEXT) {
			throw ApiException.field(field, "Tối đa " + MAX_TEXT + " ký tự");
		}
		return s;
	}
}
