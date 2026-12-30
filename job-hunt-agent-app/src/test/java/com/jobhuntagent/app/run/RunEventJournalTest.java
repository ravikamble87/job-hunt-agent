package com.jobhuntagent.app.run;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
import com.jobhuntagent.domain.RunMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

// Not @Transactional: the parallel writers need real commits.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RunEventJournalTest {

	private final JdbcClient jdbcClient;

	private final RunRepository repository;

	private final RunEventJournal journal;

	private final RunQueries queries;

	private final TransactionOperations transaction;

	private Attempt attempt;

	@Autowired
	RunEventJournalTest(JdbcClient jdbcClient, RunRepository repository, RunEventJournal journal, RunQueries queries,
			TransactionOperations transaction) {
		this.jdbcClient = jdbcClient;
		this.repository = repository;
		this.journal = journal;
		this.queries = queries;
		this.transaction = transaction;
	}

	@BeforeEach
	void insertRun() {
		deleteRuns();
		long runId = jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, deadline_at)
				VALUES ('2026-12-18', 'FULL', 'MANUAL', 'RUNNING', now() + interval '30 minutes') RETURNING id
				""").query(Long.class).single();
		attempt = repository.findAttempt(runId);
	}

	@AfterEach
	void deleteRuns() {
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Test
	void kindsInTheDatabaseMatchTheJavaEnum() {
		String definition = jdbcClient
			.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_run_event_kind'"
					+ " AND connamespace = current_schema()::regnamespace")
			.query(String.class)
			.single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(RunEventKind.values()).map(Enum::name).toList());
	}

	@Test
	void onlyEventsAfterTheGivenNumberAreReturned() {
		say("one");
		say("two");
		say("three");

		assertThat(events(0)).extracting(RunEventView::message).containsExactly("one", "two", "three");
		assertThat(events(1)).extracting(RunEventView::seq).containsExactly(2, 3);
		assertThat(events(3)).isEmpty();
		assertThat(queries.findEvents(-1, 0)).isEmpty();
	}

	@Test
	void parallelWritersGetNumbersWithoutGapsOrDuplicates() {
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (int i = 0; i < 50; i++) {
				executor.execute(() -> say("parallel"));
			}
		}

		assertThat(events(0)).extracting(RunEventView::seq)
			.containsExactlyElementsOf(IntStream.rangeClosed(1, 50).boxed().toList());
	}

	@Test
	void nulCharactersAreReplacedButEscapedOnesAreKept() {
		String text = "a\0b and \\u0000";

		journal.appendNow(attempt, DailyStep.CONNECTIONS, RunEventKind.SAY, text, Map.of("text", text));

		assertThat(events(0)).singleElement().satisfies(event -> {
			assertThat(event.message()).isEqualTo("a\uFFFDb and \\u0000");
			assertThat(event.detail().get("text").asString()).isEqualTo("a\uFFFDb and \\u0000");
		});
	}

	@Test
	void anotherAttemptCannotWrite() {
		Attempt other = new Attempt(attempt.runId(), LocalDate.of(2026, 12, 18), RunMode.FULL,
				OffsetDateTime.parse("2026-12-18T03:15:00Z"));

		assertThatExceptionOfType(AttemptLostException.class)
			.isThrownBy(() -> journal.append(other, null, RunEventKind.SAY, "not mine", null));
		assertThat(events(0)).isEmpty();
	}

	@Test
	void wordsOfAStepSurviveARollbackOfItsOwnTransaction() {
		transaction.executeWithoutResult(status -> {
			say("already said");
			status.setRollbackOnly();
		});

		assertThat(events(0)).extracting(RunEventView::message).containsExactly("already said");
	}

	private void say(String message) {
		new StepEvents(journal, attempt, DailyStep.CONNECTIONS).say(message);
	}

	private List<RunEventView> events(int after) {
		return queries.findEvents(attempt.runId(), after).orElseThrow();
	}

}
