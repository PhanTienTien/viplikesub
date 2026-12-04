package com.viplikesub.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import com.viplikesub.common.Money;

/**
 * Nội dung tin Telegram "đơn mới" cho admin (mã cảnh báo {@code order_new}), ghi khi đơn có kết quả gửi đối tác cuối
 * cùng. Chỉ admin đọc nên được ghi tên đối tác; chuỗi lấy từ phản hồi đối tác đã được client che key.
 */
final class OrderNotice {

	static final String CODE = com.viplikesub.alert.Alert.ORDER_NEW;

	private OrderNotice() {
	}

	/** @param outcome kết quả gửi, VD "Đã gửi, mã smm17 555001". */
	static String text(Order o, String username, String partnerServiceId, String outcome) {
		StringBuilder b = new StringBuilder();
		b.append("Đơn mới #").append(o.getId()).append(" — ").append(outcome).append('\n');
		b.append("Khách: ").append(username == null ? "#" + o.getUserId() : username);
		if (o.getApiRequestHash() != null) {
			b.append(" (qua API bán lại)");
		}
		b.append('\n');
		b.append("Gói: ").append(o.getPackageName());
		if (partnerServiceId != null) {
			b.append(" (dịch vụ smm17 ").append(partnerServiceId).append(')');
		}
		b.append('\n');
		b.append("Link: ").append(o.getLink()).append('\n');
		b.append("Số lượng: ").append(group(String.valueOf(o.getQuantity())));
		b.append(" · Tiền: ").append(vnd(o.getTotal())).append(" (").append(unit(o.getUnitPrice())).append("/lượt)");
		if (o.getComments() != null) {
			List<String> lines = CommentList.parse(o.getComments());
			b.append("\nBình luận: ").append(lines.size()).append(" dòng");
		}
		if (o.getNote() != null && !o.getNote().isBlank()) {
			b.append("\nGhi chú khách: ").append(o.getNote().strip());
		}
		return b.toString();
	}

	/** "1234567.50" → "1.234.567,50đ"; "50.00" → "50đ". */
	static String vnd(BigDecimal v) {
		BigDecimal s = v.setScale(Money.AMOUNT_SCALE, RoundingMode.UNNECESSARY).stripTrailingZeros();
		return decimal(s.scale() < 0 ? s.setScale(0) : s) + "đ";
	}

	/** Giá mỗi lượt: tối thiểu 2 số lẻ. "0.05" → "0,05đ", "0.0525" → "0,0525đ". */
	static String unit(BigDecimal v) {
		return decimal(new BigDecimal(Money.unit(v))) + "đ";
	}

	/** Chỉ cho số không âm (tiền đơn, giá mỗi lượt). */
	private static String decimal(BigDecimal v) {
		String plain = v.toPlainString();
		int dot = plain.indexOf('.');
		String intPart = dot < 0 ? plain : plain.substring(0, dot);
		String frac = dot < 0 ? "" : plain.substring(dot + 1);
		if (frac.length() == 1) {
			frac = frac + "0";
		}
		return group(intPart) + (frac.isEmpty() ? "" : "," + frac);
	}

	private static String group(String digits) {
		StringBuilder b = new StringBuilder(digits);
		for (int i = b.length() - 3; i > 0; i -= 3) {
			b.insert(i, '.');
		}
		return b.toString();
	}
}
