package com.jobhuntagent.app.security;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Lets exactly one Google account in, after Google has confirmed who the user is. */
class AllowedEmailOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

	private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;

	private final String allowedEmail;

	AllowedEmailOidcUserService(OAuth2UserService<OidcUserRequest, OidcUser> delegate, String allowedEmail) {
		this.delegate = delegate;
		this.allowedEmail = allowedEmail;
	}

	@Override
	public OidcUser loadUser(OidcUserRequest request) {
		OidcUser user = delegate.loadUser(request);
		// An unverified address proves nothing: anyone could have typed it into their account.
		if (!Boolean.TRUE.equals(user.getEmailVerified()) || !allowedEmail.equalsIgnoreCase(user.getEmail())) {
			throw new OAuth2AuthenticationException(
					new OAuth2Error("access_denied", "This Google account is not allowed to sign in.", null));
		}
		return user;
	}

}
