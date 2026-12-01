package com.viplikesub.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.viplikesub.auth.AuthUser;

/** Gói yêu thích của chính người đang đăng nhập. */
@RestController
@RequestMapping("/api/me/favorites")
public class FavoriteController {

	private final FavoriteService favorites;

	public FavoriteController(FavoriteService favorites) {
		this.favorites = favorites;
	}

	@GetMapping
	public FavoriteService.View list(@AuthenticationPrincipal AuthUser me) {
		return favorites.view(me.id());
	}

	@PutMapping("/{packageId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void add(@AuthenticationPrincipal AuthUser me, @PathVariable Long packageId) {
		favorites.add(me.id(), packageId);
	}

	@DeleteMapping("/{packageId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(@AuthenticationPrincipal AuthUser me, @PathVariable Long packageId) {
		favorites.remove(me.id(), packageId);
	}
}
