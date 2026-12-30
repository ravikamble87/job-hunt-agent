package com.jobhuntagent.app.sweep;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PortalGateTest {

	private static final String JOBS = "https://portal.example.com/java-jobs";

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			403 | https://portal.example.com/jobs           | <p>x</p>                               | refused
			429 | https://portal.example.com/jobs           | <p>x</p>                               | refused
			200 | https://portal.example.com/nlogin/login   | <p>x</p>                               | sign in
			200 | https://portal.example.com/jobs           | <p>Please confirm you are human</p>    | a human
			200 | https://portal.example.com/jobs           | <iframe src='/recaptcha/x'></iframe>   | a human
			200 | https://portal.example.com/jobs           | <p>Enter the OTP we sent</p>           | one-time password
			200 | https://portal.example.com/jobs           | <input type='password'>                | sign in
			200 | https://portal.example.com/jobs           | <title>Access Denied</title>           | refused
			""")
	void stopsWithAReason(int status, String url, String html, String reason) {
		assertThat(PortalGate.reasonToStop(status, url, html, false)).get().asString().contains(reason);
	}

	@Test
	void aNormalPageMayMentionCaptchasAndLogins() {
		String html = "<a href='/login'>Login</a><script>captcha()</script><p>Experience with captcha and OTP</p>";

		assertThat(PortalGate.reasonToStop(200, JOBS, html, true)).isEmpty();
	}

	@ParameterizedTest
	@CsvSource({ "https://portal.example.com/job-listings-login-systems-lead-1", "https://portal.example.com/blogin" })
	void aJobAboutLoginsIsNotALoginPage(String url) {
		assertThat(PortalGate.reasonToStop(200, url, "<p>x</p>", true)).isEmpty();
	}

}
