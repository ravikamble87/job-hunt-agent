package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.outreach.Outbox.Outgoing;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.verify.Output;
import com.jobhuntagent.app.verify.OutputVerifier;
import com.jobhuntagent.app.verify.Rule;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Mails first, because they take no time; then LinkedIn, slowly. */
@Component
class ApprovedMessageSender implements OutreachSender {

	/** The place of the mailbox in the list of agents. */
	static final String GMAIL = "gmail";

	interface Pause {

		void sleep(Duration length) throws InterruptedException;

	}

	private interface Channel {

		Delivery deliver(Outgoing action, Progress progress) throws AgentStoppedException, InterruptedException;

	}

	private final Outbox outbox;

	private final MailSender mail;

	private final LinkedInMessenger linkedIn;

	private final AgentRunner runner;

	private final AgentRuns runs;

	private final OutputVerifier verifier;

	private final SendWindow window;

	private final LinkedInSettings settings;

	private final Clock clock;

	private final Pause pause;

	private volatile boolean stopping;

	@Autowired
	ApprovedMessageSender(Outbox outbox, MailSender mail, LinkedInMessenger linkedIn, AgentRunner runner, AgentRuns runs,
			OutputVerifier verifier, SendWindow window, LinkedInSettings settings, Clock clock) {
		this(outbox, mail, linkedIn, runner, runs, verifier, window, settings, clock, Thread::sleep);
	}

	ApprovedMessageSender(Outbox outbox, MailSender mail, LinkedInMessenger linkedIn, AgentRunner runner, AgentRuns runs,
			OutputVerifier verifier, SendWindow window, LinkedInSettings settings, Clock clock, Pause pause) {
		this.outbox = outbox;
		this.mail = mail;
		this.linkedIn = linkedIn;
		this.runner = runner;
		this.runs = runs;
		this.verifier = verifier;
		this.window = window;
		this.settings = settings;
		this.clock = clock;
		this.pause = pause;
	}

	@Override
	public void send(boolean afterProblem) throws InterruptedException {
		stopping = false;
		if (!window.isOpen()) {
			return;
		}
		if (mail.connected() && canSend(ActionType.EMAIL) && (afterProblem || !hadProblem(GMAIL))) {
			runner.run(GMAIL, AgentType.OUTREACH_SENDER, null, progress -> summary(sendAll(ActionType.EMAIL, this::mail, progress, false)));
		}
		if (linkedIn.enabled() && !runs.isDailyRunGoingOn() && (canSend(ActionType.LINKEDIN_INVITE) || canSend(ActionType.LINKEDIN_MESSAGE))
				&& (afterProblem || !hadProblem(PortalSettings.LINKEDIN))) {
			runner.run(PortalSettings.LINKEDIN, AgentType.OUTREACH_SENDER, null, progress -> {
				int messages = sendAll(ActionType.LINKEDIN_MESSAGE,
						(action, now) -> linkedIn.message(action.contact(), action.text(), now), progress, false);
				return summary(messages + sendAll(ActionType.LINKEDIN_INVITE,
						(action, now) -> linkedIn.invite(action.contact(), action.text(), now), progress, messages > 0));
			});
		}
	}

	@Override
	public void stop() {
		stopping = true;
	}

	private boolean canSend(ActionType type) {
		return outbox.leftToday(type) > 0 && outbox.hasApproved(type);
	}

	/** A captcha or a sign-in page does not go away by trying again. */
	private boolean hadProblem(String place) {
		Instant today = BusinessTime.startOfDay(clock.instant());
		return runs.findLatest(today)
			.stream()
			.anyMatch(run -> run.portal().equals(place) && run.agent() == AgentType.OUTREACH_SENDER
					&& run.status() == AgentRunStatus.STOPPED);
	}

	private static String summary(int sent) {
		return (sent == 1) ? "1 message sent." : sent + " messages sent.";
	}

	/** Returns how many went out. */
	private int sendAll(ActionType type, Channel channel, Progress progress, boolean restFirst)
			throws AgentStoppedException, InterruptedException {
		int sent = 0;
		boolean rest = restFirst;
		// Asked again before each one: the daily run may want LinkedIn, or the office hours may end.
		while (!stopping && window.isOpen() && canSend(type)) {
			if (type != ActionType.EMAIL) {
				if (rest) {
					rest(progress);
				}
				if (stopping || runs.isDailyRunGoingOn() || !window.isOpen()) {
					break;
				}
			}
			rest = true;
			Optional<Outgoing> next = outbox.take(type);
			if (next.isEmpty()) {
				break;
			}
			if (send(next.get(), channel, progress)) {
				sent++;
			}
		}
		return sent;
	}

	private boolean send(Outgoing action, Channel channel, Progress progress) throws AgentStoppedException, InterruptedException {
		progress.doing("Writing to " + action.contact().name() + ".");
		Delivery delivery = null;
		try {
			delivery = channel.deliver(action, progress);
		}
		catch (AgentStoppedException | InterruptedException ex) {
			delivery = new Delivery.NotSent(null);
			throw ex;
		}
		finally {
			// An interrupt would break the database connection.
			boolean interrupted = Thread.interrupted();
			switch (delivery) {
				case Delivery.Sent done -> outbox.sent(action, done.conversation());
				case Delivery.NotSent refused when refused.reason() == null -> outbox.putBack(action);
				case Delivery.NotSent refused -> outbox.notSent(action, refused.reason());
				case Delivery.Unclear unclear -> outbox.unclear(action);
				// An error nobody expected.
				case null -> outbox.unclear(action);
			}
			if (interrupted) {
				Thread.currentThread().interrupt();
			}
		}
		verifier.verify(Output.ofWork(AgentType.OUTREACH_SENDER, "action:" + action.id(),
				"The message to " + action.contact().name() + " was sent.",
				Rule.holds(delivery instanceof Delivery.Sent, "Nobody confirmed that it was sent.")), progress.events());
		switch (delivery) {
			case Delivery.Sent done -> progress.events().say("I wrote to " + action.contact().name() + ".");
			case Delivery.NotSent refused -> progress.events().say("I did not write to " + action.contact().name() + ". " + refused.reason());
			case Delivery.Unclear unclear -> throw new AgentStoppedException("I am not sure whether the message to "
					+ action.contact().name() + " was sent. " + unclear.reason() + " I will not send it again.");
		}
		return delivery instanceof Delivery.Sent;
	}

	private Delivery mail(Outgoing action, Progress progress) throws AgentStoppedException, InterruptedException {
		try {
			return new Delivery.Sent(mail.send(action.contact().email(), action.subject(), action.text()));
		}
		catch (MailException ex) {
			return switch (ex.kind()) {
				case NOT_NOW -> throw new AgentStoppedException(ex.getMessage());
				case REFUSED -> new Delivery.NotSent(ex.getMessage());
				case UNCLEAR -> new Delivery.Unclear(ex.getMessage());
			};
		}
	}

	/** In short steps, so that it ends soon when the app is closed. */
	private void rest(Progress progress) throws InterruptedException {
		long seconds = ThreadLocalRandom.current().nextLong(settings.minDelaySeconds(), settings.maxDelaySeconds() + 1L);
		progress.waiting("Waiting before the next message, so that LinkedIn is not rushed.", Duration.ofSeconds(seconds));
		for (long i = 0; i < seconds && !stopping; i++) {
			pause.sleep(Duration.ofSeconds(1));
		}
	}

}
