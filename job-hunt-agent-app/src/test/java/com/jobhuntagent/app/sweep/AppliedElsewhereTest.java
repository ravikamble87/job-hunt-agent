package com.jobhuntagent.app.sweep;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.app.settings.PathSettings;
import com.jobhuntagent.domain.AppliedBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class AppliedElsewhereTest {

	private static final String HEADER = "\uFEFFdate,title,company,location,url,status\r\n";

	private final ApplicationClaims claims = Mockito.mock(ApplicationClaims.class);

	private final JobPostings postings = Mockito.mock(JobPostings.class);

	@TempDir
	private Path folder;

	@Test
	void claimsOnlyWhatWasAppliedTo() throws IOException {
		write(HEADER + "2026-12-02,\"Lead, Java\",\"The \"\"Globex\"\" Co\",Pune,https://a.example.com/1,applied\r\n"
				+ "someday,Architect,Initech,\"Pune,\nMumbai\",,Applied (one click)\r\n"
				+ "2026-12-02,Lead,Hooli,Pune,,new\r\n2026-12-02,Lead,Acme,Pune,,skipped (not applied)\r\n");
		Mockito.when(claims.recordApplied(any(), any(), any(), any(), any())).thenReturn(true);

		assertThat(elsewhere(folder.toString()).remember()).isEqualTo(2);

		verify(claims).recordApplied(null, "alpha", JobFingerprint.of("The \"Globex\" Co", "Lead, Java", "Pune"),
				LocalDate.of(2026, 12, 2), AppliedBy.IMPORT);
		verify(claims).recordApplied(eq(null), eq("alpha"), eq(JobFingerprint.of("Initech", "Architect", "Pune")),
				eq(LocalDate.of(2026, 12, 19)), eq(AppliedBy.IMPORT));
		verifyNoMoreInteractions(claims);
	}

	@Test
	void theSamePostingIsClaimedAlsoIfItIsWrittenDifferently() throws IOException {
		write(HEADER + "2026-12-02,Lead,Globex,Pune/Kolkata,https://a.example.com/job-123456,applied\r\n");
		JobFingerprint onPortal = JobFingerprint.of("Globex", "Lead", "Kolkata, Pune");
		Mockito.when(postings.findByLink("https://a.example.com/job-123456"))
			.thenReturn(List.of(new JobPostings.Match(7, onPortal)));
		Mockito.when(claims.recordApplied(any(), any(), any(), any(), any())).thenReturn(true);

		assertThat(elsewhere(folder.toString()).remember()).isEqualTo(1);

		verify(claims).recordApplied(7L, "alpha", onPortal, LocalDate.of(2026, 12, 2), AppliedBy.IMPORT);
	}

	@Test
	void aListThatCannotBeReadIsAnErrorAndNotAnEmptyList() throws IOException {
		assertThatIllegalStateException().isThrownBy(() -> elsewhere(folder.resolve("missing").toString()).remember());
		for (String broken : new String[] { "date,title\n1,2\n", HEADER + "2026-12-02,Lead,Globex\n", HEADER + "\"open" }) {
			write(broken);
			assertThatIllegalStateException().isThrownBy(() -> elsewhere(folder.toString()).remember());
		}
		assertThat(elsewhere(null).remember()).isZero();
	}

	private void write(String csv) throws IOException {
		Files.createDirectories(folder.resolve("Alpha"));
		Files.writeString(folder.resolve("Alpha/shortlisted-jobs.csv"), csv);
	}

	private AppliedElsewhere elsewhere(String lists) {
		return new AppliedElsewhere(new PathSettings("private", "t", "a", "r", "c", ".", "o", "w", "b", lists), claims, postings,
				Clock.fixed(Instant.parse("2026-12-18T19:00:00Z"), ZoneOffset.UTC));
	}

}
