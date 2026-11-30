package com.viplikesub.order;

import java.util.Arrays;
import java.util.List;

import com.viplikesub.common.ApiException;

/** Danh sách bình luận cho dịch vụ Custom Comments: mỗi dòng 1 bình luận, bỏ dòng trống, cắt khoảng trắng đầu / cuối. */
public final class CommentList {

	public static final int MAX_LINE = 500;

	private CommentList() {
	}

	public static List<String> parse(String raw) {
		if (raw == null) {
			return List.of();
		}
		return Arrays.stream(raw.split("\\R")).map(String::strip).filter(s -> !s.isEmpty()).toList();
	}

	/** Bắt buộc có ít nhất 1 dòng và mỗi dòng ≤ {@value #MAX_LINE} ký tự. */
	public static List<String> require(String raw) {
		List<String> lines = parse(raw);
		if (lines.isEmpty()) {
			throw ApiException.field("comments", "Nhập ít nhất một bình luận (mỗi dòng 1 bình luận)");
		}
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).length() > MAX_LINE) {
				throw ApiException.field("comments", "Bình luận dòng " + (i + 1) + " dài quá " + MAX_LINE + " ký tự");
			}
		}
		return lines;
	}

	public static String join(List<String> lines) {
		return String.join("\n", lines);
	}
}
