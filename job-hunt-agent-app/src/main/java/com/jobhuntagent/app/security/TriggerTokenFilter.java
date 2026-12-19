package com.jobhuntagent.app.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates a request that carries the right token; any other stays anonymous and is
 * rejected later. Not a bean: Spring Boot would add it to every request, not just one chain.
 */
class TriggerTokenFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Run-Trigger-Token";

	private final byte[] expectedToken;

	TriggerTokenFilter(String expectedToken) {
		this.expectedToken = expectedToken.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String token = request.getHeader(HEADER);
		// isEqual takes the same time wherever the first difference is, unlike String.equals.
		if (token != null && MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), expectedToken)) {
			SecurityContext context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(new PreAuthenticatedAuthenticationToken("run-trigger", null,
					AuthorityUtils.createAuthorityList("RUN_TRIGGER")));
			SecurityContextHolder.setContext(context);
		}
		chain.doFilter(request, response);
	}

}
