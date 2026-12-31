package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.ActionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link OutreachSender} has to do. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
abstract class OutreachSenderContractTest {

	/** A Friday, 12:00 in India. */
	static final Instant NOON = Instant.parse("2026-12-18T06:30:00Z");

	/** How the other side behaves. */
	interface Behaviour {

		Delivery deliver() throws AgentStoppedException;

	}

	/** The texts that went out, or may have. */
	final List<String> delivered = new CopyOnWriteArrayList<>();

	Behaviour behaviour = () -> new Delivery.Sent("t1");

	boolean mailConnected = true;

	OutreachData data;

	@Autowired
	JdbcClient jdbcClient;

	/** With the limits of the example settings: five each. It reports through the fields above. */
	abstract OutreachSender sender(Clock clock);

	@BeforeEach
	void prepare() {
		data = new OutreachData(jdbcClient);
		data.clean();
	}

	@AfterEach
	void clean() {
		data.clean();
	}

	/** The most important rule of all. */
	@Test
	void onlyWhatIsApprovedIsSent() throws Exception {
		for (ActionType type : List.of(ActionType.EMAIL, ActionType.LINKEDIN_INVITE, ActionType.LINKEDIN_MESSAGE)) {
			for (ActionStatus status : ActionStatus.values()) {
				data.message(type, status);
			}
		}

		sender(at(NOON)).send(false);
		sender(at(NOON)).send(true);

		assertThat(delivered).hasSize(3);
		assertThat(data.count("SELECT count(*) FROM action WHERE status = 'APPROVED'")).isZero();
	}

	@Test
	void neverMoreThanTheDailyLimitAndTheRestOnTheNextDay() throws Exception {
		IntStream.range(0, 7).forEach(i -> data.message(ActionType.EMAIL, ActionStatus.APPROVED));

		sender(at(NOON)).send(false);
		sender(at(NOON)).send(true);
		assertThat(delivered).hasSize(5);
		// Saturday and Sunday are no working days.
		sender(at(NOON.plusSeconds(86_400))).send(false);
		assertThat(delivered).hasSize(5);
		sender(at(NOON.plusSeconds(3 * 86_400))).send(false);
		assertThat(delivered).hasSize(7).doesNotHaveDuplicates();
	}

	@Test
	void severalSendersDoNotSendTwice() throws Exception {
		IntStream.range(0, 7).forEach(i -> data.message(ActionType.EMAIL, ActionStatus.APPROVED));
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<?>> all = IntStream.range(0, 6).<Future<?>>mapToObj(i -> executor.submit(() -> {
				sender(at(NOON)).send(true);
				return null;
			})).toList();
			for (Future<?> one : all) {
				one.get();
			}
		}

		assertThat(delivered).hasSizeLessThanOrEqualTo(5).isNotEmpty().doesNotHaveDuplicates();
	}

	@Test
	void nobodyIsWrittenToAtNight() throws Exception {
		data.message(ActionType.EMAIL, ActionStatus.APPROVED);

		sender(at(Instant.parse("2026-12-18T03:59:00Z"))).send(true);
		sender(at(Instant.parse("2026-12-18T12:30:00Z"))).send(true);
		assertThat(delivered).isEmpty();
		sender(at(Instant.parse("2026-12-18T04:00:00Z"))).send(true);
		assertThat(delivered).hasSize(1);
	}

	@Test
	void whoWantsNoMessagesGetsNone() throws Exception {
		long action = data.message(ActionType.EMAIL, ActionStatus.APPROVED);
		data.update("UPDATE contact SET do_not_contact_at = now()");

		sender(at(NOON)).send(true);

		assertThat(delivered).isEmpty();
		assertThat(data.state(action)).isEqualTo("APPROVED");
	}

	@Test
	void withoutGmailMailsWait() throws Exception {
		mailConnected = false;
		long action = data.message(ActionType.EMAIL, ActionStatus.APPROVED);

		sender(at(NOON)).send(true);

		assertThat(data.state(action)).isEqualTo("APPROVED");
		assertThat(data.count("SELECT count(*) FROM agent_run")).isZero();
	}

	@Test
	void aMessageThatMayBeOutIsNeverRepeated() throws Exception {
		long first = data.message(ActionType.LINKEDIN_INVITE, ActionStatus.APPROVED);
		long second = data.message(ActionType.LINKEDIN_INVITE, ActionStatus.APPROVED);
		behaviour = () -> new Delivery.Unclear("No answer.");
		sender(at(NOON)).send(true);

		assertThat(data.state(first)).startsWith("SENT: I am not sure");
		// Something is wrong there, so it stopped.
		assertThat(data.state(second)).isEqualTo("APPROVED");

		behaviour = () -> {
			throw new IllegalStateException("Something nobody expected");
		};
		sender(at(NOON)).send(true);
		assertThat(data.state(second)).startsWith("SENT: I am not sure");
		assertThat(delivered).hasSize(2);
		assertThat(used("linkedin:invite")).isEqualTo(2);
	}

	@Test
	void aWarningStopsItForTheDay() throws Exception {
		long action = data.message(ActionType.LINKEDIN_MESSAGE, ActionStatus.APPROVED);
		data.message(ActionType.LINKEDIN_MESSAGE, ActionStatus.APPROVED);
		behaviour = () -> {
			throw new AgentStoppedException("Are you a human?");
		};

		sender(at(NOON)).send(false);
		sender(at(NOON)).send(false);

		assertThat(delivered).hasSize(1);
		assertThat(data.state(action)).isEqualTo("APPROVED");
		assertThat(used("linkedin:message")).isZero();
		behaviour = () -> new Delivery.Sent(null);
		// The user has looked at it.
		sender(at(NOON)).send(true);
		assertThat(data.state(action)).isEqualTo("SENT");
	}

	@Test
	void aRefusedMessageIsShownAndCostsNothing() throws Exception {
		long action = data.message(ActionType.EMAIL, ActionStatus.APPROVED);
		behaviour = () -> new Delivery.NotSent("The address does not look right.");

		sender(at(NOON)).send(false);

		assertThat(data.state(action)).isEqualTo("FAILED: The address does not look right.");
		assertThat(used("email")).isZero();
	}

	/** LinkedIn must see one visitor at a time. */
	@Test
	void linkedInWaitsForTheDailyRun() throws Exception {
		data.message(ActionType.LINKEDIN_INVITE, ActionStatus.APPROVED);
		data.message(ActionType.EMAIL, ActionStatus.APPROVED);
		data.update("""
				INSERT INTO daily_run (run_date, trigger_type, status, started_at, deadline_at)
				VALUES ('2026-12-18', 'MANUAL', 'RUNNING', now(), now() + interval '1 hour')
				""");

		sender(at(NOON)).send(false);

		assertThat(delivered).hasSize(1);
		data.update("UPDATE daily_run SET status = 'SUCCEEDED'");
		sender(at(NOON)).send(false);
		assertThat(delivered).hasSize(2);
	}

	@Test
	void whatWentOutHasATimeAndAVerdict() throws Exception {
		long action = data.message(ActionType.EMAIL, ActionStatus.APPROVED);

		sender(at(NOON)).send(false);

		assertThat(data.count("SELECT count(*) FROM action WHERE conversation_id = 't1' AND sent_at = '" + NOON + "'")).isEqualTo(1);
		assertThat(data.count("SELECT count(*) FROM verification WHERE subject = 'action:" + action + "'")).isEqualTo(1);
	}

	private int used(String counter) {
		return data.count("SELECT COALESCE(sum(used), 0) FROM daily_counter WHERE name = '" + counter + "'");
	}

	static Clock at(Instant now) {
		return Clock.fixed(now, ZoneOffset.UTC);
	}

}
