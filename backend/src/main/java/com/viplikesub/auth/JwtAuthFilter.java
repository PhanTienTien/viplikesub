package com.viplikesub.auth;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Đọc Bearer token, kiểm tra với DB ở MỖI request: user còn tồn tại, không bị khoá, token_version khớp. Nhờ vậy khoá
 * tài khoản hoặc đổi mật khẩu làm mất hiệu lực token cũ ngay lập tức. Token hợp lệ → ghi lịch sử truy cập (có giãn cách).
 */
public class JwtAuthFilter extends OncePerRequestFilter {

	private final JwtService jwt;
	private final UserRepository users;
	private final LoginHistoryService history;

	public JwtAuthFilter(JwtService jwt, UserRepository users, LoginHistoryService history) {
		this.jwt = jwt;
		this.users = users;
		this.history = history;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader("Authorization");
		if (header != null && header.startsWith("Bearer ")) {
			JwtService.Parsed parsed = jwt.parse(header.substring(7).trim());
			if (parsed != null) {
				User user = users.findById(parsed.userId()).orElse(null);
				if (user != null && !user.isLocked() && user.getTokenVersion() == parsed.tokenVersion()) {
					AuthUser principal = new AuthUser(user.getId(), user.getUsername(), user.getRole());
					var auth = new UsernamePasswordAuthenticationToken(principal, null,
							List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
					SecurityContextHolder.getContext().setAuthentication(auth);
					history.access(user.getId(), LoginHistoryService.Client.of(request));
				}
			}
		}
		chain.doFilter(request, response);
	}
}
