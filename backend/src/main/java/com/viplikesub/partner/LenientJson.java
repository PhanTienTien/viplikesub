package com.viplikesub.partner;

import java.math.BigDecimal;

import tools.jackson.databind.JsonNode;

/** smm17 trả số lúc là số, lúc là chuỗi ("0.035", "1000"); bool lúc là true / 1 / "true". Đọc linh hoạt. */
final class LenientJson {

	private LenientJson() {
	}

	static String text(JsonNode node, String field) {
		JsonNode v = node.get(field);
		if (v == null || v.isNull()) {
			return null;
		}
		if (v.isString()) {
			return v.asString().trim();
		}
		if (v.isNumber() || v.isBoolean()) {
			return v.asString();
		}
		return null;
	}

	static BigDecimal decimal(JsonNode node, String field) {
		JsonNode v = node.get(field);
		if (v == null || v.isNull()) {
			return null;
		}
		try {
			if (v.isNumber()) {
				return v.decimalValue();
			}
			if (v.isString() && !v.asString().isBlank()) {
				return new BigDecimal(v.asString().trim().replace(",", ""));
			}
		} catch (NumberFormatException | ArithmeticException e) {
			return null;
		}
		return null;
	}

	static Long whole(JsonNode node, String field) {
		BigDecimal d = decimal(node, field);
		if (d == null) {
			return null;
		}
		try {
			return d.stripTrailingZeros().longValueExact();
		} catch (ArithmeticException e) {
			return null;
		}
	}

	static boolean bool(JsonNode node, String field) {
		JsonNode v = node.get(field);
		if (v == null || v.isNull()) {
			return false;
		}
		if (v.isBoolean()) {
			return v.booleanValue();
		}
		if (v.isNumber()) {
			return v.intValue() != 0;
		}
		if (v.isString()) {
			String s = v.asString().trim().toLowerCase();
			return s.equals("true") || s.equals("1") || s.equals("yes");
		}
		return false;
	}
}
