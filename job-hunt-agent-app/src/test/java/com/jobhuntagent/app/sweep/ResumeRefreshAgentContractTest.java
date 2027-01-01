package com.jobhuntagent.app.sweep;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalApplierContractTest.ScriptedTab;
import com.jobhuntagent.app.verify.Verification;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.Verdict;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;

import static org.assertj.core.api.Assertions.assertThat;

class ResumeRefreshAgentContractTest extends PortalRefreshAgentContractTest {

	/** Late in the evening before, for the rest of the world: in India it is the 19th. */
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T20:00:00Z"), ZoneOffset.UTC);

	private static final String PROFILE = "<button>Upload</button><input type='file' id='cv'><p>Uploaded  On: %s</p>";

	@TempDir
	private Path folder;

	private Path resume;

	@BeforeEach
	void writeResume() throws Exception {
		resume = Files.writeString(folder.resolve("cv.pdf"), "test");
	}

	@Override
	PortalRefreshAgent agent(ScriptedTab tab) {
		PortalBrowser browser = new PortalBrowser() {

			@Override
			public PortalTab openTab(String portalUrl) {
				return tab;
			}

			@Override
			public ApplyTab openTabToApply(String portalUrl) {
				return tab;
			}

		};
		return new ResumeRefreshAgent(browser, (output, events) -> {
			List<String> problems = output.rules().stream().map(rule -> rule.problem(output.text())).flatMap(Optional::stream).toList();
			return new Verification(problems.isEmpty() ? Verdict.RULES_ONLY : Verdict.FAILED, problems);
		}, resume, CLOCK, Duration.ZERO);
	}

	@Override
	PortalSettings portal() {
		return portal(new PortalSettings.Refresh("https://alpha.example.com/profile", List.of(), "#cv", null, null,
				List.of("Uploaded on: {dd-MM-yyyy}")));
	}

	@Override
	PortalSettings portalWithoutProfile() {
		return portal(null);
	}

	@Override
	String oldProfile() {
		return PROFILE.formatted("18-12-2026 09:22");
	}

	@Override
	String freshProfile() {
		return PROFILE.formatted("19-12-2026 01:30");
	}

	@Test
	void theDayIsWrittenAsThePortalWritesIt() {
		LocalDate day = LocalDate.of(2026, 12, 5);
		assertThat(ResumeRefreshAgent.withDate("Uploaded on {MMM dd, yyyy}", day)).isEqualTo("Uploaded on Dec 05, 2026");
		assertThat(ResumeRefreshAgent.withDate("Your resume has been updated!", day)).isEqualTo("Your resume has been updated!");
	}

	/** Instahyre writes the first days of a month with a zero, as seen on 2027-01-01. */
	@Test
	void theFirstDaysOfAMonthAreRecognisedOnInstahyre() {
		YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new FileSystemResource("../private.example/config/portals.yaml"));
		Properties all = yaml.getObject();
		String entry = all.stringPropertyNames().stream()
			.filter(key -> key.endsWith(".name") && all.getProperty(key).equals("instahyre"))
			.findFirst().orElseThrow().replace(".name", ".refresh.proof[");

		assertThat(all.stringPropertyNames().stream().filter(key -> key.startsWith(entry))
			.map(key -> ResumeRefreshAgent.withDate(all.getProperty(key), LocalDate.of(2027, 1, 1))))
			.anyMatch("Last updated on Jan 01, 2027 at 5:18:44 PM"::contains);
	}

	private static PortalSettings portal(PortalSettings.Refresh refresh) {
		return new PortalSettings("alpha", "https://alpha.example.com", true, List.of(ApplyMethod.QUICK), List.of("java"), 5,
				1, 2, 5, null, "a[href*='/job']", refresh, null);
	}

}
