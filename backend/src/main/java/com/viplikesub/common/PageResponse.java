package com.viplikesub.common;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public record PageResponse<T>(List<T> items, int page, int size, long total) {

	public static final int MAX_SIZE = 100;

	public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
		return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getNumber(), page.getSize(),
				page.getTotalElements());
	}

	/** Trang bắt đầu từ 0; kích thước bị kẹp trong [1, MAX_SIZE]. */
	public static Pageable request(int page, int size, Sort sort) {
		return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_SIZE), sort);
	}
}
