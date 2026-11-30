package com.viplikesub.auth;

import com.viplikesub.user.Role;

/** Người dùng đã xác thực, gắn vào SecurityContext cho mỗi request. */
public record AuthUser(Long id, String username, Role role) {
}
