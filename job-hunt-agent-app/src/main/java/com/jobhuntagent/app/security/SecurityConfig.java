package com.jobhuntagent.app.security;

import java.io.IOException;

import com.jobhuntagent.app.settings.LoginSettings;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestHeaderRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

	private static final String LOGIN_PATH = "/oauth2/authorization/google";

	/** Pages a person opens directly; the login leads back to them. */
	private static final RequestMatcher VIEWER_PAGES = new OrRequestMatcher(
			PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/run/today"),
			PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/run.html"),
			PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/jobs.html"),
			PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/tools.html"));

	private static final RequestMatcher LOGIN_PAGES = new OrRequestMatcher(
			PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/"), VIEWER_PAGES);

	/**
	 * Only for trigger calls that carry the token header. No session, so the token cannot be
	 * turned into a login; no CSRF check, because browsers never add this header by themselves.
	 */
	@Bean
	@Order(1)
	SecurityFilterChain triggerTokenChain(HttpSecurity http, LoginSettings settings) throws Exception {
		return http
			.securityMatcher(new AndRequestMatcher(
					PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/runs/trigger"),
					new RequestHeaderRequestMatcher(TriggerTokenFilter.HEADER)))
			.authorizeHttpRequests(requests -> requests.anyRequest().hasAuthority("RUN_TRIGGER"))
			.addFilterBefore(new TriggerTokenFilter(settings.runTriggerToken()), AnonymousAuthenticationFilter.class)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable)
			.exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized()))
			.build();
	}

	/** Everything else: signed in with Google, or 401. */
	@Bean
	@Order(2)
	SecurityFilterChain browserChain(HttpSecurity http, LoginSettings settings) throws Exception {
		AllowedEmailOidcUserService userService = new AllowedEmailOidcUserService(new OidcUserService(),
				settings.allowedEmail());
		return http
			.authorizeHttpRequests(requests -> requests
				// Otherwise the error page of a failed request would itself be a 401 and hide the error.
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
				.anyRequest().authenticated())
			.oauth2Login(login -> login
				.userInfoEndpoint(userInfo -> userInfo.oidcUserService(userService))
				.defaultSuccessUrl("/")
				.failureHandler(SecurityConfig::showLoginFailure))
			// The page reads the CSRF token from a cookie and sends it back as a header.
			.csrf(CsrfConfigurer::spa)
			.requestCache(cache -> cache.requestCache(viewerPagesOnly()))
			.exceptionHandling(errors -> errors.authenticationEntryPoint(loginForPages())
				.accessDeniedHandler(unauthorizedUnlessSignedIn()))
			.build();
	}

	/** Remembering any other request would create a session for every rejected API call. */
	private static RequestCache viewerPagesOnly() {
		HttpSessionRequestCache cache = new HttpSessionRequestCache();
		cache.setRequestMatcher(VIEWER_PAGES);
		// No "?continue" in the address after the login.
		cache.setMatchingRequestParameterName(null);
		return cache;
	}

	/** Only pages lead to the login; a program calling the API gets a plain 401. */
	private static AuthenticationEntryPoint loginForPages() {
		return (request, response, ex) -> {
			if (LOGIN_PAGES.matches(request)) {
				response.sendRedirect(LOGIN_PATH);
			}
			else {
				unauthorized().commence(request, response, ex);
			}
		};
	}

	/**
	 * The CSRF check comes before the login check, so a call without either would get a 403.
	 * The real problem is the missing login.
	 */
	private static AccessDeniedHandler unauthorizedUnlessSignedIn() {
		AccessDeniedHandler forbidden = new AccessDeniedHandlerImpl();
		return (request, response, ex) -> {
			if (SecurityContextHolder.getContext().getAuthentication() == null) {
				response.setStatus(HttpStatus.UNAUTHORIZED.value());
			}
			else {
				forbidden.handle(request, response, ex);
			}
		};
	}

	private static AuthenticationEntryPoint unauthorized() {
		return new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);
	}

	/** Plain text instead of a redirect, which would start the next login attempt at once. */
	private static void showLoginFailure(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException ex) throws IOException {
		response.setStatus(HttpStatus.FORBIDDEN.value());
		response.setContentType(MediaType.TEXT_PLAIN_VALUE);
		response.getWriter().write("Sign-in failed. " + ex.getMessage());
	}

}
