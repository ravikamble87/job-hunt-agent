package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.domain.AppliedBy;
import com.jobhuntagent.domain.ClaimStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Permission to apply. An agent reserves a job before it clicks, and afterwards says how it
 * went. This makes sure that no job is applied to twice and no daily cap is exceeded, also
 * with several agents at once and when the app stops halfway.
 */
@Repository
class ApplicationClaims {

	private static final Logger log = LoggerFactory.getLogger(ApplicationClaims.class);

	static final String TOTAL = "apply:total";

	sealed interface Reservation {
	}

	record Reserved(long claimId) implements Reservation {
	}

	/** The reason is a sentence for the user. */
	record Refused(String reason) implements Reservation {
	}

	/** {@code url} is null if the job itself was never stored. */
	record Application(LocalDate appliedOn, String company, String title, String portal, ClaimStatus status,
			AppliedBy appliedBy, String url) {
	}

	private record Claim(String portal, LocalDate claimedOn, ClaimStatus status) {
	}

	private final JdbcClient jdbcClient;

	private final DailyCaps caps;

	private final TransactionOperations transaction;

	private final Clock clock;

	ApplicationClaims(JdbcClient jdbcClient, DailyCaps caps, TransactionOperations transaction, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.caps = caps;
		this.transaction = transaction;
		this.clock = clock;
	}

	/**
	 * Claims the job and uses one place of each cap, or does neither. {@code totalCap} 0 means
	 * no limit in total. All callers lock in the same order (claim, portal, total), so they
	 * can wait for each other but never block each other for good.
	 */
	Reservation reserve(long jobId, String portal, JobFingerprint fingerprint, int portalCap, int totalCap) {
		LocalDate today = today();
		return transaction.execute(status -> {
			Optional<Long> claimId = insert(jobId, portal, fingerprint, today, ClaimStatus.RESERVED, AppliedBy.AGENT);
			if (claimId.isEmpty()) {
				return new Refused(describe(fingerprint));
			}
			if (!caps.tryUse(today, counter(portal), portalCap)) {
				status.setRollbackOnly();
				return new Refused("today's limit of " + portalCap + " for " + portal + " is reached");
			}
			// Counted without a limit too, so that one that is set later in the day is right.
			if (!caps.tryUse(today, TOTAL, (totalCap == 0) ? Integer.MAX_VALUE : totalCap)) {
				status.setRollbackOnly();
				return new Refused("today's limit of " + totalCap + " in total is reached");
			}
			return new Reserved(claimId.get());
		});
	}

	/** The portal has confirmed the application. */
	void confirm(long claimId) {
		finish(claimId, ClaimStatus.APPLIED);
	}

	/** The click may have worked. The job stays claimed and the place stays used. */
	void markUnconfirmed(long claimId) {
		finish(claimId, ClaimStatus.UNCONFIRMED);
	}

	/** Nothing was sent, for certain. The job and the places are free again. */
	void release(long claimId) {
		transaction.executeWithoutResult(status -> {
			Claim claim = jdbcClient
				.sql("DELETE FROM application_claim WHERE id = :id AND status = 'RESERVED' RETURNING portal, claimed_on, status")
				.param("id", claimId)
				.query(Claim.class)
				.optional()
				.orElseThrow(() -> notReserved(claimId));
			// The day of the claim, not today: the two differ around midnight.
			caps.giveBack(claim.claimedOn(), counter(claim.portal()));
			caps.giveBack(claim.claimedOn(), TOTAL);
		});
	}

	/**
	 * Records an application the agent did not make. It uses no place, because the caps limit
	 * the agent and not the user. Returns false if the job was already claimed.
	 */
	boolean recordApplied(Long jobId, String portal, JobFingerprint fingerprint, LocalDate appliedOn, AppliedBy by) {
		return insert(jobId, portal, fingerprint, appliedOn, ClaimStatus.APPLIED, by).isPresent();
	}

	/**
	 * The user looked and says whether the application was sent. Only an application that is
	 * not confirmed can be taken back; its place stays used, which is the careful side.
	 */
	void settle(long jobId, String portal, JobFingerprint fingerprint, boolean sent) {
		if (!sent) {
			jdbcClient.sql("DELETE FROM application_claim WHERE fingerprint = :fingerprint AND status = 'UNCONFIRMED'")
				.param("fingerprint", fingerprint.value())
				.update();
		}
		else if (!recordApplied(jobId, portal, fingerprint, today(), AppliedBy.USER)) {
			jdbcClient
				.sql("""
						UPDATE application_claim SET status = 'APPLIED', updated_at = :now
						WHERE fingerprint = :fingerprint AND status = 'UNCONFIRMED'
						""")
				.param("fingerprint", fingerprint.value())
				.param("now", clock.instant().atOffset(ZoneOffset.UTC))
				.update();
		}
	}

	/** The latest first. Without a posting, company and title are the plain words of the fingerprint. */
	List<Application> findAll() {
		return jdbcClient.sql("""
				SELECT c.claimed_on AS applied_on, COALESCE(p.company, split_part(c.fingerprint, '|', 1)) AS company,
				    COALESCE(p.title, split_part(c.fingerprint, '|', 2)) AS title, c.portal, c.status, c.applied_by, p.url
				FROM application_claim c LEFT JOIN job_posting p ON p.id = c.job_id
				ORDER BY c.claimed_on DESC, c.id DESC
				""").query(Application.class).list();
	}

	/**
	 * A claim still reserved when the app starts belongs to an agent that was stopped while it
	 * was applying. Nobody knows whether it got to the click.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void closeAbandoned() {
		int closed = jdbcClient
			.sql("UPDATE application_claim SET status = 'UNCONFIRMED', updated_at = :now WHERE status = 'RESERVED'")
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.update();
		if (closed > 0) {
			log.warn("{} application(s) were interrupted; please check them on the portal", closed);
		}
	}

	private Optional<Long> insert(Long jobId, String portal, JobFingerprint fingerprint, LocalDate day,
			ClaimStatus status, AppliedBy by) {
		return jdbcClient.sql("""
				INSERT INTO application_claim (fingerprint, portal, job_id, claimed_on, status, applied_by, updated_at)
				VALUES (:fingerprint, :portal, :jobId, :day, :status, :by, :now)
				ON CONFLICT (fingerprint) DO NOTHING RETURNING id
				""")
			.param("fingerprint", fingerprint.value())
			.param("portal", portal)
			.param("jobId", jobId)
			.param("day", day)
			.param("status", status.name())
			.param("by", by.name())
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.optional();
	}

	private void finish(long claimId, ClaimStatus status) {
		int rows = jdbcClient
			.sql("UPDATE application_claim SET status = :status, updated_at = :now WHERE id = :id AND status = 'RESERVED'")
			.param("id", claimId)
			.param("status", status.name())
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.update();
		if (rows == 0) {
			throw notReserved(claimId);
		}
	}

	private String describe(JobFingerprint fingerprint) {
		return jdbcClient.sql("SELECT portal, claimed_on, status FROM application_claim WHERE fingerprint = :fingerprint")
			.param("fingerprint", fingerprint.value())
			.query(Claim.class)
			.optional()
			.map(claim -> switch (claim.status()) {
				case APPLIED -> "already applied via " + claim.portal() + " on " + claim.claimedOn();
				case RESERVED -> "being applied to right now via " + claim.portal();
				case UNCONFIRMED -> "perhaps already applied via " + claim.portal() + " on " + claim.claimedOn()
						+ "; please check there";
			})
			// Released between the two statements.
			.orElse("another agent was working on it");
	}

	private static IllegalStateException notReserved(long claimId) {
		return new IllegalStateException("Claim " + claimId + " is not reserved");
	}

	private LocalDate today() {
		return BusinessTime.dateOf(clock.instant());
	}

	static String counter(String portal) {
		return "apply:" + portal;
	}

}
