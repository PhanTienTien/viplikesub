package com.viplikesub.order;

/** Trạng thái gửi đơn sang đối tác. */
public enum SubmissionState {
	QUEUED, SENDING, RETRY_WAIT, SENT, REJECTED,
	/** Không biết đối tác đã tạo đơn hay chưa. KHÔNG BAO GIỜ tự gửi lại. */
	UNKNOWN
}
