package com.viplikesub.reseller;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Tối đa {@value #PER_MINUTE} lần / phút / khoá (cửa sổ cố định, trong bộ nhớ; đầu mỗi phút xoá hết nên không phình). */
@Component
public class RateLimiter {

	public static final int PER_MINUTE = 60;

	private final LongSupplier clock;
	private final Map<String, Integer> counts = new HashMap<>();
	private long window = -1;

	@Autowired
	public RateLimiter() {
		this(System::currentTimeMillis);
	}

	RateLimiter(LongSupplier clock) {
		this.clock = clock;
	}

	public synchronized boolean allow(String id) {
		long w = clock.getAsLong() / 60_000;
		if (w != window) {
			window = w;
			counts.clear();
		}
		return counts.merge(id, 1, Integer::sum) <= PER_MINUTE;
	}
}
