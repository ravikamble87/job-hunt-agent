package com.jobhuntagent.app.sweep;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** Recognizes the pages at which the agent has to stop. */
final class PortalGate {

	private static final Pattern CAPTCHA = Pattern
		.compile("captcha|are you (a )?human|you are human|not a robot|unusual (traffic|activity)", Pattern.CASE_INSENSITIVE);

	private static final Pattern DENIED = Pattern.compile("access denied|forbidden|blocked|too many requests",
			Pattern.CASE_INSENSITIVE);

	/** Whole parts of the path only: "/jobs-login-systems-lead" is a job. */
	private static final Pattern LOGIN_PATH = Pattern.compile("/(n?login|sign-?in|authenticate|checkpoint|authwall|uas)(/|$)",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern ONE_TIME_PASSWORD = Pattern.compile("\\b(otp|one[- ]time password|verification code)\\b",
			Pattern.CASE_INSENSITIVE);

	private PortalGate() {
	}

	/**
	 * The reason to stop, for the user. Normal pages mention captchas and logins in their
	 * scripts and menus, so the content only counts if the expected one is missing.
	 */
	static Optional<String> reasonToStop(int status, String url, String html, boolean complete) {
		if (status == 401 || status == 403 || status == 429) {
			return Optional.of("The site refused the visit (" + status + "). Try again later.");
		}
		if (LOGIN_PATH.matcher(Optional.ofNullable(URI.create(url).getRawPath()).orElse("")).find()) {
			return Optional.of("The site wants you to sign in.");
		}
		if (complete) {
			return Optional.empty();
		}
		Document page = Jsoup.parse(html);
		String text = page.title() + "\n" + page.body().text();
		if (CAPTCHA.matcher(text).find() || !page.select("iframe[src*=captcha], iframe[src*=challenge]").isEmpty()) {
			return Optional.of("The site asks whether you are a human.");
		}
		if (ONE_TIME_PASSWORD.matcher(text).find()) {
			return Optional.of("The site asks for a one-time password.");
		}
		if (!page.select("input[type=password]").isEmpty()) {
			return Optional.of("The site wants you to sign in.");
		}
		if (DENIED.matcher(page.title()).find()) {
			return Optional.of("The site refused the visit. Try again later.");
		}
		return Optional.empty();
	}

}
