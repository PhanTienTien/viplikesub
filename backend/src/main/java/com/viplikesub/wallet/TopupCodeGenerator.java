package com.viplikesub.wallet;

import java.security.SecureRandom;

import org.springframework.stereotype.Component;

/** Mã nạp dạng NAP + 6 ký tự base32 (A–Z, 2–7): không có 0/1/O/I dễ nhầm khi khách gõ nội dung chuyển khoản. */
@Component
public class TopupCodeGenerator {

	static final String PREFIX = "NAP";
	static final int LENGTH = 6;
	private static final char[] ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

	private final SecureRandom random = new SecureRandom();

	public String next() {
		StringBuilder sb = new StringBuilder(PREFIX.length() + LENGTH).append(PREFIX);
		for (int i = 0; i < LENGTH; i++) {
			sb.append(ALPHABET[random.nextInt(ALPHABET.length)]);
		}
		return sb.toString();
	}
}
