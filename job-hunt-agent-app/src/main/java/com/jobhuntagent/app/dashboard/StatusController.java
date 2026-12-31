package com.jobhuntagent.app.dashboard;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.llm.LlmClient;
import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.AgentRunStatus;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the Today page and the banners on every page show. "Today" is the day in India. */
@RestController
@RequestMapping("/api/status")
class StatusController {

	enum BannerKind {

		LOOK_AT_AGENT, AI_PAUSED, COST_LIMIT, GMAIL

	}

	/** Something the user has to know or do. {@code page} is where to do it, or null. */
	record Banner(BannerKind kind, String text, String page) {
	}

	/** {@code limit} is null if there is none. */
	record Used(String name, int used, Integer limit) {
	}

	record Counts(int goodJobs, int toApprove, int approved, int byHand) {
	}

	/** {@code agents} is the latest work of each agent today. */
	record Status(List<Banner> banners, Counts counts, List<Used> limits, BigDecimal costThisMonth, BigDecimal costLimit,
			List<AgentRun> agents) {
	}

	private final JdbcClient jdbcClient;

	private final AgentRuns runs;

	private final LlmClient models;

	private final MailSender mail;

	private final JobHuntSettings settings;

	private final Clock clock;

	StatusController(JdbcClient jdbcClient, AgentRuns runs, LlmClient models, MailSender mail, JobHuntSettings settings,
			Clock clock) {
		this.jdbcClient = jdbcClient;
		this.runs = runs;
		this.models = models;
		this.mail = mail;
		this.settings = settings;
		this.clock = clock;
	}

	@GetMapping
	Status status() {
		Instant dayStart = BusinessTime.startOfDay(clock.instant());
		LocalDate today = BusinessTime.dateOf(clock.instant());
		List<AgentRun> agents = runs.findLatest(dayStart);
		BigDecimal cost = models.spentThisMonth();
		return new Status(banners(agents, cost), counts(dayStart), limits(today), cost, settings.cost().monthlyLimitInr(),
				agents);
	}

	private List<Banner> banners(List<AgentRun> agents, BigDecimal cost) {
		List<Banner> banners = new ArrayList<>();
		for (AgentRun run : agents) {
			if (run.status() == AgentRunStatus.STOPPED || run.status() == AgentRunStatus.FAILED) {
				banners.add(new Banner(BannerKind.LOOK_AT_AGENT, StringUtils.capitalize(run.portal()) + ": " + run.message(), "/"));
			}
		}
		models.paused().forEach((provider, reason) -> banners.add(new Banner(BannerKind.AI_PAUSED,
				"AI paused (" + StringUtils.capitalize(provider.name().toLowerCase()) + "): " + reason, null)));
		if (cost.compareTo(settings.cost().monthlyLimitInr()) >= 0) {
			banners.add(new Banner(BannerKind.COST_LIMIT,
					"The cost limit of this month is reached. AI that costs money stops until next month.", "/settings.html"));
		}
		if (!mail.connected()) {
			banners.add(new Banner(BannerKind.GMAIL, "Gmail is not connected yet. Approved mails wait until you connect it.",
					"/settings.html"));
		}
		return banners;
	}

	private Counts counts(Instant dayStart) {
		return jdbcClient.sql("""
				SELECT (SELECT count(*) FROM job_posting WHERE score >= :good AND archived_at IS NULL AND first_seen_at >= :start) AS good_jobs,
				    (SELECT count(*) FROM action WHERE status = 'PROPOSED' AND archived_at IS NULL) AS to_approve,
				    (SELECT count(*) FROM action WHERE status = 'APPROVED' AND archived_at IS NULL) AS approved,
				    (SELECT count(*) FROM job_posting p WHERE archived_at IS NULL AND score >= :good
				        AND (apply_here = false OR EXISTS (SELECT 1 FROM action a WHERE a.type = 'APPLY' AND a.fingerprint = p.fingerprint AND a.status = 'FAILED'))
				        AND NOT EXISTS (SELECT 1 FROM action a WHERE a.type = 'APPLY' AND a.fingerprint = p.fingerprint AND a.status = 'REJECTED')
				        AND NOT EXISTS (SELECT 1 FROM application_claim c WHERE c.fingerprint = p.fingerprint)) AS by_hand
				""")
			.param("good", settings.apply().minMatchScore())
			.param("start", dayStart.atOffset(ZoneOffset.UTC))
			.query(Counts.class)
			.single();
	}

	private List<Used> limits(LocalDate today) {
		List<Used> limits = new ArrayList<>();
		int total = settings.apply().totalDailyCap();
		limits.add(new Used("Applications", used(today, "apply:total"), (total == 0) ? null : total));
		limits.add(new Used("LinkedIn invitations", used(today, "linkedin:invite"), settings.linkedin().dailyInvites()));
		limits.add(new Used("LinkedIn messages", used(today, "linkedin:message"), settings.linkedin().dailyMessages()));
		limits.add(new Used("E-mails", used(today, "email"), settings.outreach().maxEmailsPerDay()));
		limits.add(new Used("Questions to Claude", models.claudeCallsToday(), settings.models().claude().dailyCallCap()));
		return limits;
	}

	private int used(LocalDate day, String counter) {
		return jdbcClient.sql("SELECT COALESCE(sum(used), 0) FROM daily_counter WHERE day = :day AND name = :name")
			.param("day", day)
			.param("name", counter)
			.query(Integer.class)
			.single();
	}

}
