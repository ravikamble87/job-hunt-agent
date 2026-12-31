package com.jobhuntagent.app.outreach;

import java.util.Optional;
import java.util.regex.Pattern;

import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.mail.MailSender.Reply;
import com.jobhuntagent.app.outreach.Outbox.Waiting;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.domain.ReplyKind;

import org.springframework.stereotype.Component;

/** Looks for answers to the mails that were sent. Answers on LinkedIn are entered by the user. */
@Component
class Replies {

	/** Too many is the careful side: the user sees the answer, and nobody is bothered. */
	private static final Pattern NO = Pattern.compile("not interested|no longer (hiring|open|available|looking|considering)|"
			+ "(position|role) (is|has been|was) (already )?(filled|closed)|unfortunately|not (a|the right) (fit|match)|unsubscribe|"
			+ "(do not|don['\u2019]t|stop) (contact|email|mail|message|write)|not hiring|no openings?|decided not to|other candidates",
			Pattern.CASE_INSENSITIVE);

	private final MailSender mail;

	private final Outbox outbox;

	private final ActionBoard board;

	Replies(MailSender mail, Outbox outbox, ActionBoard board) {
		this.mail = mail;
		this.outbox = outbox;
		this.board = board;
	}

	/** Returns how many there are. */
	int collect(Progress progress) throws AgentStoppedException, InterruptedException {
		int found = 0;
		for (Waiting waiting : outbox.findWaiting()) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			Optional<Reply> reply;
			try {
				reply = mail.findReply(waiting.conversationId());
			}
			catch (MailException ex) {
				throw new AgentStoppedException(ex.getMessage());
			}
			if (reply.isEmpty()) {
				continue;
			}
			found++;
			if (reply.get().undelivered()) {
				board.undelivered(waiting.id());
			}
			else {
				board.replied(waiting.id(), NO.matcher(reply.get().text()).find() ? ReplyKind.NOT_INTERESTED : ReplyKind.OTHER,
						reply.get().text());
			}
			progress.found(1, 1);
		}
		return found;
	}

}
