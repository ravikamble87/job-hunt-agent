package com.jobhuntagent.app.sweep;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChromeProblemTest {

	@Test
	void saysWhichWindowToClose() {
		assertThat(ChromePortalBrowser.whyNotOpened("Opening in existing browser session. This usually means that the profile is already in use."))
			.startsWith("The Chrome window for signing in is still open.");
		assertThat(ChromePortalBrowser.whyNotOpened("Chromium distribution 'chrome' is not found"))
			.startsWith("Chrome did not open. Is it installed?")
			.endsWith("is not found");
	}

}
