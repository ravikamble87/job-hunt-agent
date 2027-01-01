package com.jobhuntagent.app.sweep;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** With the real Chrome, without a window. Skipped where Chrome is not installed. */
class ChromePortalBrowserContractTest extends PortalBrowserContractTest {

	/** Chrome may hold its files a moment longer than the test. */
	@TempDir(cleanup = CleanupMode.NEVER)
	private static Path profile;

	private static ChromePortalBrowser browser;

	@BeforeAll
	static void open() {
		assumeTrue(Stream.of("C:/Program Files/Google/Chrome/Application/chrome.exe", "/opt/google/chrome/chrome")
			.anyMatch(chrome -> Files.exists(Path.of(chrome))), "Chrome is not installed");
		browser = new ChromePortalBrowser(profile, true, 1500);
	}

	@AfterAll
	static void close() {
		if (browser != null) {
			browser.close();
		}
	}

	@Override
	PortalBrowser browser() {
		return browser;
	}

	/** The fake tab of the agent tests accepts selectors that Chrome rejects. */
	@ParameterizedTest
	@ValueSource(strings = { NaukriAgent.CARD, NaukriAgent.JOB_DATA, NaukriApplier.APPLY, NaukriApplier.SIGNED_OUT,
			NaukriApplier.ALREADY_APPLIED, NaukriApplier.CONFIRMATION, NaukriApplier.CHAT_TEXT, NaukriApplier.CHAT_SEND })
	void chromeUnderstandsTheSelectorsOfTheAgents(String selector) throws Exception {
		assertThat(loadsWithout(selector)).isTrue();
	}

	@Test
	void aPageThatWasNotUnderstoodIsKeptInTheProfile() throws Exception {
		try (ApplyTab tab = browser.openTabToApply("https://portal.example.com")) {
			tab.keepPage();
		}

		assertThat(profile.resolve("page-not-understood-portal.example.com.html")).content().contains("<html>");
	}

	@Test
	void theProfileIsKeptOutOfGit() throws Exception {
		browser.openTab("https://portal.example.com").close();

		assertThat(profile.resolve(".gitignore")).hasContent("*");
	}

}
