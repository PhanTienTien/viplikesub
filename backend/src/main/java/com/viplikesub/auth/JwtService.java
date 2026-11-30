package com.viplikesub.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.viplikesub.user.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

	static final String CLAIM_TOKEN_VERSION = "tv";
	private static final int MIN_SECRET_BYTES = 32;

	private final SecretKey key;
	private final Duration ttl;

	public JwtService(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.ttl}") Duration ttl) {
		byte[] bytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
		if (bytes.length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("JWT_SECRET phải dài tối thiểu " + MIN_SECRET_BYTES + " byte");
		}
		this.key = Keys.hmacShaKeyFor(bytes);
		this.ttl = ttl;
	}

	public String issue(User user) {
		Instant now = Instant.now();
		return Jwts.builder()
				.subject(String.valueOf(user.getId()))
				.claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(ttl)))
				.signWith(key)
				.compact();
	}

	public record Parsed(Long userId, int tokenVersion) {
	}

	/** Trả null nếu token sai chữ ký, hết hạn hoặc sai định dạng. */
	public Parsed parse(String token) {
		try {
			Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
			Number tv = claims.get(CLAIM_TOKEN_VERSION, Number.class);
			if (claims.getSubject() == null || tv == null) {
				return null;
			}
			return new Parsed(Long.valueOf(claims.getSubject()), tv.intValue());
		} catch (JwtException | IllegalArgumentException e) {
			return null;
		}
	}
}
