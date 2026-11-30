package com.viplikesub.auth;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.viplikesub.IntegrationTest;

class AuthApiTest extends IntegrationTest {

	@Test
	void registerCreatesCustomerWithEmptyWallet() throws Exception {
		Account a = register();
		mvc.perform(auth(get("/api/me"), a.token()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username").value(a.username()))
				.andExpect(jsonPath("$.role").value("CUSTOMER"))
				.andExpect(jsonPath("$.tier").value("REGULAR"));
		mvc.perform(auth(get("/api/me/wallet"), a.token()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.balance").value("0.00"));
	}

	@Test
	void duplicateUsernameAndEmailAreRejectedWith400() throws Exception {
		Account a = register();
		mvc.perform(json(post("/api/auth/register"), """
				{"username":"%s","email":"%s","password":"password-123"}""".formatted(a.username().toUpperCase(),
				a.email().toUpperCase())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.username").exists())
				.andExpect(jsonPath("$.fields.email").exists());
	}

	@Test
	void invalidRegistrationInputIsRejected() throws Exception {
		mvc.perform(json(post("/api/auth/register"), """
				{"username":"a b","email":"not-an-email","password":"short"}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.username").exists())
				.andExpect(jsonPath("$.fields.email").exists())
				.andExpect(jsonPath("$.fields.password").exists());
	}

	@Test
	void loginWorksWithUsernameOrEmail() throws Exception {
		Account a = register();
		login(a.username(), a.password());
		login(a.email(), a.password());
		login(a.username().toUpperCase(), a.password());
	}

	@Test
	void wrongPasswordOrUnknownUserGives401() throws Exception {
		Account a = register();
		mvc.perform(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"wrong-password"}""".formatted(a.username())))
				.andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/auth/login"), """
				{"identifier":"nobody_here","password":"wrong-password"}"""))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void changingPasswordInvalidatesOldToken() throws Exception {
		Account a = register();
		String oldToken = a.token();
		String body = body(mvc.perform(json(auth(post("/api/me/password"), oldToken), """
				{"currentPassword":"%s","newPassword":"new-password-456"}""".formatted(a.password())))
				.andExpect(status().isOk()).andReturn());
		String newToken = com.jayway.jsonpath.JsonPath.read(body, "$.token");

		mvc.perform(auth(get("/api/me"), oldToken)).andExpect(status().isUnauthorized());
		mvc.perform(auth(get("/api/me"), newToken)).andExpect(status().isOk());
		login(a.username(), "new-password-456");
	}

	@Test
	void changingPasswordRequiresCurrentPassword() throws Exception {
		Account a = register();
		mvc.perform(json(auth(post("/api/me/password"), a.token()), """
				{"currentPassword":"wrong","newPassword":"new-password-456"}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.currentPassword").exists());
	}

	@Test
	void lockedUserIsLoggedOutAndCannotLogIn() throws Exception {
		Account a = register();
		mvc.perform(json(auth(post("/api/admin/users/" + a.id() + "/lock"), adminToken()), """
				{"reason":"test khoá"}""")).andExpect(status().isOk());

		mvc.perform(auth(get("/api/me"), a.token())).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/auth/login"), """
				{"identifier":"%s","password":"%s"}""".formatted(a.username(), a.password())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error").value("account_locked"));
	}

	@Test
	void tamperedOrMissingTokenGives401() throws Exception {
		Account a = register();
		mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
		mvc.perform(auth(get("/api/me"), a.token() + "x")).andExpect(status().isUnauthorized());
	}

	@Test
	void customerCannotUseAdminApi() throws Exception {
		Account a = register();
		mvc.perform(auth(get("/api/admin/users"), a.token())).andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
	}

	@Test
	void updateProfileEmail() throws Exception {
		Account a = register();
		Account b = register();
		mvc.perform(json(auth(put("/api/me"), a.token()), """
				{"email":"%s"}""".formatted(b.email())))
				.andExpect(status().isBadRequest());
		mvc.perform(json(auth(put("/api/me"), a.token()), """
				{"email":"NEW_%s"}""".formatted(a.email())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value("new_" + a.email()));
	}

	@Test
	void unknownApiPathGives404NotGeneric500() throws Exception {
		Account a = register();
		mvc.perform(auth(get("/api/khong-ton-tai"), a.token()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value("not_found"));
	}

	@Test
	void malformedJsonGives400() throws Exception {
		mvc.perform(json(post("/api/auth/login"), "{not json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("không hợp lệ")));
	}
}
