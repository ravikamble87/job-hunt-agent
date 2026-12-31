package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.mail.MailSender.Reply;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.ReplyKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.tuple;

/** The decisions of the user, the answers of others, and putting things away. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ActionBoardTest {

	private final ActionBoard board;

	private final Outbox outbox;

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final JobHuntSettings settings;

	private final ApplicationEventPublisher publisher;

	private final OutreachData data;

	@Autowired
	ActionBoardTest(ActionBoard board, Outbox outbox, JdbcClient jdbcClient, TransactionOperations transaction,
			JobHuntSettings settings, ApplicationEventPublisher publisher) {
		this.board = board;
		this.outbox = outbox;
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.settings = settings;
		this.publisher = publisher;
		this.data = new OutreachData(jdbcClient);
	}

	@BeforeEach
	@AfterEach
	void clean() {
		data.clean();
	}

	@Test
	void approvesAllThatTheUserSawButNotWhatWasRejected() {
		long first = data.message(ActionType.EMAIL, ActionStatus.PROPOSED);
		long second = data.action(ActionType.APPLY, ActionStatus.PROPOSED, null, "NULL");
		long rejected = data.message(ActionType.EMAIL, ActionStatus.PROPOSED);
		long unseen = data.message(ActionType.EMAIL, ActionStatus.PROPOSED);
		board.reject(rejected);

		assertThat(board.approve(List.of(first, second))).isEqualTo(2);

		assertThat(List.of(first, second, rejected, unseen)).extracting(data::state)
			.containsExactly("APPROVED", "APPROVED", "REJECTED", "PROPOSED");
		assertThat(board.find(false)).extracting(ActionView::id).containsExactly(unseen, second, first, rejected);
	}

	@Test
	void whatIsOnItsWayCannotBeChanged() {
		for (ActionStatus status : List.of(ActionStatus.SENDING, ActionStatus.SENT, ActionStatus.DONE)) {
			long action = data.message(ActionType.EMAIL, status);

			assertThat(board.approve(List.of(action))).isZero();
			assertThat(board.reject(action)).isZero();
			assertThat(board.undo(action)).isZero();
			assertThat(board.edit(action, null, "New")).isFalse();
			assertThat(data.state(action)).isEqualTo(status.name());
		}
	}

	@Test
	void theUserCanRewriteADraft() {
		long invite = data.message(ActionType.LINKEDIN_INVITE, ActionStatus.PROPOSED);
		data.update("UPDATE action SET warning = 'A wrong number.'");

		assertThat(board.edit(invite, "Not for an invitation", " My words ")).isTrue();

		assertThat(board.find(false)).singleElement().satisfies(view -> {
			assertThat(view.text()).isEqualTo("My words");
			assertThat(view.subject()).isNull();
			assertThat(view.warning()).isNull();
			assertThat(view.jobs()).hasSize(1);
		});
		assertThatIllegalArgumentException().isThrownBy(() -> board.edit(invite, null, "x".repeat(251))).withMessageContaining("250");
		assertThatIllegalArgumentException().isThrownBy(() -> board.edit(invite, null, " "));
	}

	@Test
	void aNoEndsAllMessagesToThatPerson() {
		long sent = data.message(ActionType.EMAIL, ActionStatus.SENT);
		long contact = data.count("SELECT contact_id FROM action WHERE id = " + sent);
		long next = data.action(ActionType.LINKEDIN_MESSAGE, ActionStatus.APPROVED, contact, "NULL");

		assertThat(board.replied(sent, ReplyKind.NOT_INTERESTED, "No, thanks")).isTrue();

		assertThat(data.state(next)).startsWith("REJECTED");
		assertThat(board.approve(List.of(next))).isZero();
		assertThat(outbox.take(ActionType.LINKEDIN_MESSAGE)).isEmpty();
	}

	@Test
	void anApprovedMailSaysThatItWaitsForGmail() {
		data.message(ActionType.EMAIL, ActionStatus.APPROVED);

		assertThat(board.find(false)).extracting(ActionView::waitingFor).containsExactly("Waiting for the Gmail connection.");
	}

	@ParameterizedTest
	@CsvSource({ "Thanks but unfortunately the role is filled, NOT_INTERESTED", "We are not interested, NOT_INTERESTED",
			"Please send your resume, OTHER" })
	void answersAreFoundAndNoticed(String text, ReplyKind kind) throws Exception {
		long action = data.message(ActionType.EMAIL, ActionStatus.SENT);
		data.update("UPDATE action SET conversation_id = 't1'");

		assertThat(collect(new Reply(text, false))).isEqualTo(1);

		assertThat(data.state(action)).isEqualTo("DONE");
		assertThat(board.find(false)).extracting(ActionView::reply, ActionView::replySummary)
			.containsExactly(tuple(kind, text));
	}

	@Test
	void anAddressThatDoesNotWorkIsNotUsedAgain() throws Exception {
		long action = data.message(ActionType.EMAIL, ActionStatus.SENT);
		data.update("UPDATE action SET conversation_id = 't1'");

		collect(new Reply("Address not found", true));

		assertThat(data.state(action)).startsWith("FAILED: The mail came back");
		assertThat(data.count("SELECT count(*) FROM contact WHERE verified")).isZero();
	}

	@Test
	void whatHasNoReplyIsPutAwayAndNothingIsDeleted() {
		long old = data.message(ActionType.EMAIL, ActionStatus.SENT);
		long applied = data.action(ActionType.APPLY, ActionStatus.DONE, null, "'2026-12-01T06:00:00Z'");
		long recent = data.action(ActionType.APPLY, ActionStatus.DONE, null, "'2026-12-02T06:00:00Z'");
		long rejected = data.action(ActionType.APPLY, ActionStatus.REJECTED, null, "NULL");
		long open = data.message(ActionType.EMAIL, ActionStatus.PROPOSED);
		int jobs = data.count("SELECT count(*) FROM job_posting");

		// 21 days after the first two, to the second.
		Archive.Result result = archive("2026-12-22T06:00:01Z").tidy();

		assertThat(result.actions()).isEqualTo(3);
		assertThat(List.of(old, applied, recent, rejected, open)).extracting(data::archived)
			.containsExactly(true, true, false, true, false);
		assertThat(data.state(old)).isEqualTo("CLOSED: No reply after 21 days.");
		assertThat(data.count("SELECT count(*) FROM job_posting")).isEqualTo(jobs);
		// The jobs of the two applications and of the closed mail; the others are still needed.
		assertThat(data.count("SELECT count(*) FROM job_posting WHERE archived_at IS NOT NULL")).isEqualTo(3);
		assertThat(board.find(true)).hasSize(3);
		assertThat(archive("2026-12-22T06:00:01Z").tidy()).isEqualTo(new Archive.Result(0, 0));
	}

	@Test
	void aMessageThatWasCutOffCountsAsSent() {
		long message = data.message(ActionType.LINKEDIN_INVITE, ActionStatus.SENDING);

		outbox.closeAbandoned();

		assertThat(data.state(message)).startsWith("SENT: I am not sure");
	}

	@Test
	void theStepsOfAnActionAreKept() {
		long action = data.message(ActionType.EMAIL, ActionStatus.PROPOSED);
		board.approve(List.of(action));
		board.undo(action);

		assertThat(board.history(action)).extracting(ActionView.HistoryEntry::status)
			.containsExactly(ActionStatus.PROPOSED, ActionStatus.APPROVED, ActionStatus.PROPOSED);
	}

	private int collect(Reply reply) throws Exception {
		MailSender mail = Mockito.mock(MailSender.class);
		Mockito.when(mail.findReply("t1")).thenReturn(Optional.of(reply));
		return new Replies(mail, outbox, board).collect(Mockito.mock(AgentRunner.Progress.class));
	}

	private Archive archive(String now) {
		return new Archive(jdbcClient, transaction, settings.outreach(), Clock.fixed(Instant.parse(now), ZoneOffset.UTC), publisher);
	}

}
