package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.sweep.ApplicationClaims.Refused;
import com.jobhuntagent.app.sweep.ApplicationClaims.Reservation;
import com.jobhuntagent.app.sweep.ApplicationClaims.Reserved;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.AppliedBy;
import com.jobhuntagent.domain.ClaimStatus;
import com.jobhuntagent.domain.PosterType;
import com.jobhuntagent.domain.ScoredBy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

// Not @Transactional: agents that work at the same time need real commits.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ApplicationClaimsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

	private final JdbcClient jdbcClient;

	private final JobPostings postings;

	private final DailyCaps caps;

	private final ApplicationClaims claims;

	/** 23:30 in India. */
	private Instant now = Instant.parse("2026-12-18T18:00:00Z");

	@Autowired
	ApplicationClaimsTest(JdbcClient jdbcClient, JobPostings postings, TransactionOperations transaction) {
		this.jdbcClient = jdbcClient;
		this.postings = postings;
		this.caps = new DailyCaps(jdbcClient);
		this.claims = new ApplicationClaims(jdbcClient, caps, transaction, new Clock() {

			@Override
			public ZoneId getZone() {
				return ZoneOffset.UTC;
			}

			@Override
			public Clock withZone(ZoneId zone) {
				return this;
			}

			@Override
			public Instant instant() {
				return now;
			}

		});
	}

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("DELETE FROM application_claim").update();
		jdbcClient.sql("DELETE FROM job_posting").update();
		jdbcClient.sql("DELETE FROM daily_counter").update();
	}

	@Test
	void theSameJobOnManyPortalsIsReservedOnce() throws Exception {
		List<Reservation> results = atTheSameTime(IntStream.range(0, 30)
			.<Callable<Reservation>>mapToObj(i -> () -> reserve(job("portal" + i, "1", "Java Lead"), 10, 100))
			.toList());

		assertThat(results).filteredOn(Reserved.class::isInstance).hasSize(1);
		// The ones that came too late used no place.
		assertThat(caps.used(TODAY, "apply:total")).isEqualTo(1);
	}

	@Test
	void parallelAgentsNeverExceedTheCaps() throws Exception {
		List<Callable<Reservation>> attempts = new ArrayList<>();
		for (String portal : List.of("alpha", "beta", "gamma")) {
			for (int i = 0; i < 20; i++) {
				String id = Integer.toString(i);
				attempts.add(() -> reserve(job(portal, id, "Java Lead " + portal + id), 6, 14));
			}
		}

		List<Reservation> results = atTheSameTime(attempts);

		// Three portals with 6 each would be 18, but the total allows 14.
		assertThat(results).filteredOn(Reserved.class::isInstance).hasSize(14);
		assertThat(caps.used(TODAY, "apply:total")).isEqualTo(14);
		for (String portal : List.of("alpha", "beta", "gamma")) {
			assertThat(caps.used(TODAY, "apply:" + portal)).isLessThanOrEqualTo(6).isEqualTo(claimsOf(portal));
		}
	}

	@Test
	void aRefusalNamesItsReason() {
		FoundJob first = job("alpha", "1", "Java Lead");
		long claimId = ((Reserved) reserve(first, 1, 0)).claimId();
		FoundJob elsewhere = job("beta", "9", "Lead - Java");
		assertThat(reserve(elsewhere, 1, 0)).isEqualTo(new Refused("being applied to right now via alpha"));

		claims.confirm(claimId);
		assertThat(reserve(elsewhere, 1, 0)).isEqualTo(new Refused("already applied via alpha on 2026-12-18"));
		assertThat(reserve(job("alpha", "2", "Architect"), 1, 0))
			.isEqualTo(new Refused("today's limit of 1 for alpha is reached"));
		assertThat(reserve(job("beta", "2", "Architect"), 1, 1))
			.isEqualTo(new Refused("today's limit of 1 in total is reached"));
		assertThat(reserve(job("beta", "3", "Architect"), 0, 0)).isInstanceOf(Refused.class);
		// A refused job stays free, and its places too.
		assertThat(claimsOf("beta")).isZero();
		assertThat(caps.used(TODAY, "apply:beta")).isZero();
	}

	@Test
	void aReleasedJobCanBeTriedAgain() {
		FoundJob job = job("alpha", "1", "Java Lead");
		claims.release(((Reserved) reserve(job, 1, 1)).claimId());

		assertThat(reserve(job, 1, 1)).isInstanceOf(Reserved.class);
	}

	@Test
	void aReleaseAfterMidnightGivesBackThePlaceOfTheDayBefore() {
		long claimId = ((Reserved) reserve(job("alpha", "1", "Java Lead"), 1, 0)).claimId();
		now = Instant.parse("2026-12-18T18:30:00Z");

		// A new day in India, so there is a place again.
		assertThat(reserve(job("alpha", "2", "Architect"), 1, 0)).isInstanceOf(Reserved.class);
		claims.release(claimId);

		assertThat(caps.used(TODAY, "apply:alpha")).isZero();
		assertThat(caps.used(TODAY.plusDays(1), "apply:alpha")).isEqualTo(1);
	}

	@Test
	void anUnclearResultIsNeverTriedAgain() {
		FoundJob job = job("alpha", "1", "Java Lead");
		long claimId = ((Reserved) reserve(job, 5, 0)).claimId();
		claims.markUnconfirmed(claimId);

		assertThat(reserve(job, 5, 0))
			.isEqualTo(new Refused("perhaps already applied via alpha on 2026-12-18; please check there"));
		assertThatIllegalStateException().isThrownBy(() -> claims.release(claimId));
		assertThat(caps.used(TODAY, "apply:alpha")).isEqualTo(1);
	}

	@Test
	void anInterruptedApplicationBecomesUnconfirmedAtTheNextStart() {
		FoundJob job = job("alpha", "1", "Java Lead");
		reserve(job, 5, 0);
		claims.closeAbandoned();

		assertThat(((Refused) reserve(job, 5, 0)).reason()).startsWith("perhaps already applied");
	}

	@Test
	void earlierApplicationsBlockTheAgentButUseNoPlace() {
		FoundJob job = job("alpha", "1", "Java Lead");
		LocalDate lastMonth = LocalDate.of(2026, 11, 20);
		assertThat(claims.recordApplied(null, "beta", job.fingerprint(), lastMonth, AppliedBy.IMPORT)).isTrue();
		assertThat(claims.recordApplied(null, "beta", job.fingerprint(), lastMonth, AppliedBy.IMPORT)).isFalse();

		assertThat(reserve(job, 5, 0)).isEqualTo(new Refused("already applied via beta on 2026-11-20"));
		assertThat(caps.used(TODAY, "apply:total")).isZero();
	}

	@Test
	void theListHasApplicationsWithAndWithoutAPosting() {
		FoundJob job = job("alpha", "1", "Senior Java Lead");
		reserve(job, 5, 0);
		claims.recordApplied(null, "beta", JobFingerprint.of("Initech Ltd", "Java Architect", "Pune"),
				LocalDate.of(2026, 11, 20), AppliedBy.IMPORT);

		assertThat(claims.findAll()).containsExactly(
				new ApplicationClaims.Application(TODAY, "Globex", "Senior Java Lead", "alpha", ClaimStatus.RESERVED,
						AppliedBy.AGENT, job.url()),
				new ApplicationClaims.Application(LocalDate.of(2026, 11, 20), "initech", "architect java", "beta",
						ClaimStatus.APPLIED, AppliedBy.IMPORT, null));
	}

	@Test
	void aPostingFoundAgainIsUpdated() {
		FoundJob job = job("alpha", "1", "Java Lead");
		JobPostings.Saved first = postings.save(job);
		JobPostings.Saved second = postings.save(new FoundJob("alpha", "1", job.url(), "Java Architect", "Globex",
				"Pune", null, null, PosterType.AGENCY, null));

		assertThat(first.isNew()).isTrue();
		assertThat(second).isEqualTo(new JobPostings.Saved(first.id(), false, false));
		assertThat(jdbcClient.sql("SELECT title, description, fingerprint, apply_method FROM job_posting").query().singleRow())
			.containsEntry("title", "Java Architect")
			.containsEntry("description", "About the job")
			.containsEntry("fingerprint", "globex|architect java|pune")
			.containsEntry("apply_method", "QUICK");
	}

	@Test
	void aScoreIsStoredWithItsReasons() {
		long id = postings.save(job("alpha", "1", "Java Lead")).id();
		postings.saveScore(id, new JobScore(7, List.of("+3 level: lead", "\"quoted\""), ScoredBy.RULES));

		assertThat(jdbcClient.sql("SELECT score, score_reasons ->> 1 AS second, scored_by FROM job_posting").query().singleRow())
			.containsEntry("score", 7)
			.containsEntry("second", "\"quoted\"")
			.containsEntry("scored_by", "RULES");
	}

	@ParameterizedTest
	@CsvSource({ "ck_job_posting_poster_type, com.jobhuntagent.domain.PosterType",
			"ck_job_posting_apply_method, com.jobhuntagent.domain.ApplyMethod",
			"ck_job_posting_scored_by, com.jobhuntagent.domain.ScoredBy",
			"ck_application_claim_status, com.jobhuntagent.domain.ClaimStatus",
			"ck_application_claim_applied_by, com.jobhuntagent.domain.AppliedBy" })
	void valuesInTheDatabaseMatchTheJavaEnums(String constraint, Class<? extends Enum<?>> type) {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
				+ " AND connamespace = current_schema()::regnamespace").param("name", constraint).query(String.class).single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(type.getEnumConstants()).map(Enum::name).toList());
	}

	private Reservation reserve(FoundJob job, int portalCap, int totalCap) {
		return claims.reserve(postings.save(job).id(), job.portal(), job.fingerprint(), portalCap, totalCap);
	}

	private static FoundJob job(String portal, String id, String title) {
		return new FoundJob(portal, id, "https://example.com/" + id, title, "Globex", "Pune", "12-18 Yrs", "About the job",
				PosterType.COMPANY, ApplyMethod.QUICK);
	}

	private int claimsOf(String portal) {
		return jdbcClient.sql("SELECT count(*) FROM application_claim WHERE portal = :portal")
			.param("portal", portal)
			.query(Integer.class)
			.single();
	}

	/** All wait for the same signal, so that they really compete. */
	private static List<Reservation> atTheSameTime(List<Callable<Reservation>> attempts) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<Reservation>> running = attempts.stream().map(attempt -> executor.submit(() -> {
				start.await();
				return attempt.call();
			})).toList();
			start.countDown();
			List<Reservation> results = new ArrayList<>();
			for (Future<Reservation> future : running) {
				results.add(future.get());
			}
			return results;
		}
	}

}
