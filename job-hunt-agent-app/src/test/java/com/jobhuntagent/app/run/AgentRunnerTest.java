package com.jobhuntagent.app.run;

import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AgentRunnerTest {

	private static final AgentType AGENT = AgentType.LINKEDIN_POST_SCOUT;

	private final JdbcClient jdbcClient;

	private final AgentRuns runs;

	private final AgentRunner runner;

	@Autowired
	AgentRunnerTest(JdbcClient jdbcClient, AgentRuns runs) {
		this.jdbcClient = jdbcClient;
		this.runs = runs;
		this.runner = new AgentRunner(runs, Clock.systemUTC());
	}

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("DELETE FROM agent_run").update();
	}

	@Test
	void everyEndHasAStatusAndASentence() throws Exception {
		assertThat(runner.run("linkedin", AGENT, null, progress -> "3 posts."))
			.isEqualTo(new Outcome(AgentRunStatus.DONE, "3 posts."));
		assertThat(runner.run("linkedin", AGENT, null, progress -> {
			throw new AgentStoppedException("The site wants you to sign in.");
		})).isEqualTo(new Outcome(AgentRunStatus.STOPPED, "The site wants you to sign in."));
		assertThat(runner.run("linkedin", AGENT, null, progress -> {
			throw new IllegalStateException("secret detail");
		})).extracting(Outcome::status).isEqualTo(AgentRunStatus.FAILED);
		assertThat(jdbcClient.sql("SELECT status FROM agent_run ORDER BY id").query(String.class).list())
			.containsExactly("DONE", "STOPPED", "FAILED");
		assertThat(jdbcClient.sql("SELECT string_agg(message, ' ') FROM agent_run").query(String.class).single())
			.doesNotContain("secret detail");
	}

	/** LinkedIn must never see two sessions at once, whoever starts them. */
	@Test
	void onlyOneAgentWorksAtAPlace() throws Exception {
		CountDownLatch working = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<Outcome> first = executor.submit(() -> runner.run("linkedin", AGENT, null, progress -> {
				working.countDown();
				goOn.await();
				return "Done.";
			}));
			assertThat(working.await(5, TimeUnit.SECONDS)).isTrue();

			assertThat(runner.run("linkedin", AgentType.LINKEDIN_JOB_SEARCH, null, progress -> "Never.").status())
				.isEqualTo(AgentRunStatus.STOPPED);
			assertThat(runner.run("web", AgentType.COMPANY_RESEARCH, null, progress -> "Elsewhere.").done()).isTrue();
			goOn.countDown();
			assertThat(first.get().done()).isTrue();
		}
	}

	@Test
	void anInterruptIsStoredAndPassedOn() {
		assertThatExceptionOfType(InterruptedException.class).isThrownBy(() -> runner.run("linkedin", AGENT, null, progress -> {
			throw new InterruptedException();
		}));
		// Some libraries report it as an error of their own.
		assertThatExceptionOfType(InterruptedException.class).isThrownBy(() -> runner.run("linkedin", AGENT, null, progress -> {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("page closed");
		}));

		assertThat(jdbcClient.sql("SELECT DISTINCT message FROM agent_run").query(String.class).list())
			.containsExactly("The time was up. What I found is saved.");
	}

	@Test
	void textFromOutsideCanHoldAnything() throws Exception {
		runner.run("web", AGENT, null, progress -> {
			progress.events().detail("a\0b", java.util.Map.of("text", "c\0d"));
			return null;
		});

		long id = jdbcClient.sql("SELECT id FROM agent_run").query(Long.class).single();
		assertThat(runs.findEvents(id, 0)).singleElement()
			.satisfies(event -> assertThat(event.message()).isEqualTo("a\uFFFDb"))
			.satisfies(event -> assertThat(event.detail().path("text").asString("")).isEqualTo("c\uFFFDd"));
	}

}
