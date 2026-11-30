package com.viplikesub.partner;

/** Lỗi khi gọi smm17. Thông điệp luôn đã được che key. */
public class PartnerException extends RuntimeException {

	public enum Kind {
		/** smm17 tắt hoặc thiếu key: không có lời gọi mạng nào. */
		DISABLED,
		/** Không kết nối được (từ chối kết nối, timeout kết nối): chắc chắn request CHƯA tới đối tác. */
		CONNECT,
		/** Lỗi IO khác (ví dụ kết nối bị ngắt giữa chừng): KHÔNG biết request đã tới đối tác hay chưa. */
		IO_UNCERTAIN,
		/** Đã gửi nhưng hết thời gian chờ đọc phản hồi. */
		READ_TIMEOUT,
		/** HTTP khác 200. */
		HTTP_STATUS,
		/** Phản hồi không phải JSON hợp lệ hoặc sai dạng mong đợi. */
		BAD_RESPONSE,
		/** Đối tác trả {"error": "..."}. */
		PARTNER_ERROR,
		/** Danh mục rỗng. */
		EMPTY
	}

	private final Kind kind;
	private final int httpStatus;

	public PartnerException(Kind kind, String maskedMessage) {
		this(kind, maskedMessage, 0);
	}

	public PartnerException(Kind kind, String maskedMessage, int httpStatus) {
		super(maskedMessage);
		this.kind = kind;
		this.httpStatus = httpStatus;
	}

	public Kind getKind() {
		return kind;
	}

	public int getHttpStatus() {
		return httpStatus;
	}
}
