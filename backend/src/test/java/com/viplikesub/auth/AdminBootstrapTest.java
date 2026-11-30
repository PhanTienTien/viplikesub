package com.viplikesub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.viplikesub.IntegrationTest;
import com.viplikesub.user.Role;
import com.viplikesub.user.User;
import com.viplikesub.user.UserRepository;
import com.viplikesub.wallet.WalletService;

class AdminBootstrapTest extends IntegrationTest {

	@Autowired
	UserRepository users;

	@Autowired
	AdminBootstrap bootstrap;

	@SuppressWarnings("unchecked")
	private static AdminBootstrap newBootstrap(UserRepository repo) {
		return new AdminBootstrap(repo, mock(WalletService.class), mock(PasswordEncoder.class), "", "", "",
				mock(ObjectProvider.class));
	}

	@Test
	void firstAdminIsCreatedFromConfigOnStartup() {
		User admin = users.findByUsername(ADMIN_USERNAME).orElseThrow();
		assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
		assertThat(users.countByRole(Role.ADMIN)).isEqualTo(1);
	}

	@Test
	void doesNothingWhenAnAdminAlreadyExists() {
		AdminBootstrap.Result r = bootstrap.bootstrap("another_admin", "another@test.local", "another-password");
		assertThat(r).isEqualTo(AdminBootstrap.Result.ADMIN_EXISTS);
		assertThat(users.findByUsername("another_admin")).isEmpty();
		assertThat(users.countByRole(Role.ADMIN)).isEqualTo(1);
	}

	@Test
	void notConfiguredOrWeakPasswordCreatesNothing() {
		UserRepository repo = mock(UserRepository.class);
		when(repo.existsByRole(Role.ADMIN)).thenReturn(false);
		AdminBootstrap b = newBootstrap(repo);

		assertThat(b.bootstrap("", "", "")).isEqualTo(AdminBootstrap.Result.NOT_CONFIGURED);
		assertThat(b.bootstrap("admin", "a@b.c", "short")).isEqualTo(AdminBootstrap.Result.NOT_CONFIGURED);
		verify(repo, never()).save(any());
	}

	@Test
	void neverTakesOverAnExistingAccount() {
		UserRepository repo = mock(UserRepository.class);
		when(repo.existsByRole(Role.ADMIN)).thenReturn(false);
		when(repo.existsByUsername("taken")).thenReturn(true);
		AdminBootstrap b = newBootstrap(repo);

		assertThat(b.bootstrap("taken", "x@y.z", "long-enough-password")).isEqualTo(AdminBootstrap.Result.CONFLICT);
		verify(repo, never()).save(any());
	}
}
