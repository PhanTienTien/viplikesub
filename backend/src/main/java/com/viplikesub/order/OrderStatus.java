package com.viplikesub.order;

/** Trạng thái đơn khách nhìn thấy. */
public enum OrderStatus {
	/** Đã trừ ví, chờ worker gửi sang đối tác. */
	QUEUED,
	/** Đã gửi; đối tác báo Pending / Processing / In progress. */
	PROCESSING,
	COMPLETED,
	/** Đối tác báo Partial, đã hoàn phần thiếu. */
	PARTIAL,
	/** Đối tác báo Canceled, đã hoàn toàn bộ. */
	CANCELED,
	/** Đối tác từ chối / hết lượt gửi lại / admin hoàn: đã hoàn toàn bộ. */
	REJECTED,
	/** Không rõ kết quả hoặc đồng bộ lỗi liên tục: admin phải xử lý. */
	NEEDS_REVIEW
}
