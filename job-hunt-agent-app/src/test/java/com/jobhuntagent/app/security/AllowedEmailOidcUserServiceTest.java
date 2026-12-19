package com.jobhuntagent.app.security;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class AllowedEmailOidcUserServiceTest {

	@ParameterizedTest
	@CsvSource({ "allowed@example.com", "Allowed@Example.com" })
	void letsTheAllowedAccountIn(String email) {
		OidcUser user = user(email, true);

		assertThat(serviceReturning(user).loadUser(null)).isSameAs(user);
	}

	@ParameterizedTest
	@CsvSource({ "other@example.com,true", "allowed@example.com.evil.com,true", "allowed@example.com,false",
			"allowed@example.com,", ",true" })
	void rejectsEveryoneElse(String email, Boolean verified) {
		assertThatExceptionOfType(OAuth2AuthenticationException.class)
			.isThrownBy(() -> serviceReturning(user(email, verified)).loadUser(null))
			.withMessageContaining("not allowed");
	}

	@Test
	void propertiesDoNotPrintTheToken() {
		assertThat(new SecurityProperties("allowed@example.com", "secret").toString()).doesNotContain("secret");
	}

	private static AllowedEmailOidcUserService serviceReturning(OidcUser user) {
		return new AllowedEmailOidcUserService(request -> user, "allowed@example.com");
	}

	private static OidcUser user(String email, Boolean verified) {
		Map<String, Object> claims = new HashMap<>(Map.of("sub", "123"));
		if (email != null) {
			claims.put("email", email);
		}
		if (verified != null) {
			claims.put("email_verified", verified);
		}
		Instant now = Instant.parse("2026-12-18T03:15:00Z");
		return new DefaultOidcUser(List.of(), new OidcIdToken("token", now, now.plusSeconds(60), claims));
	}

}
