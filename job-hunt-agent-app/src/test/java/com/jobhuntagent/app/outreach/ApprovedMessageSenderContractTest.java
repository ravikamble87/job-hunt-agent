package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.util.Optional;

import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.sweep.DailyCaps;
import com.jobhuntagent.app.verify.OutputVerifier;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionOperations;

class ApprovedMessageSenderContractTest extends OutreachSenderContractTest {

	@Autowired
	private TransactionOperations transaction;

	@Autowired
	private DailyCaps caps;

	@Autowired
	private JobHuntSettings settings;

	@Autowired
	private ApplicationEventPublisher publisher;

	@Autowired
	private OutputVerifier verifier;

	@Override
	OutreachSender sender(Clock clock) {
		AgentRuns runs = runs(clock);
		return new ApprovedMessageSender(new Outbox(jdbcClient, transaction, caps, settings, clock, publisher), new Mailbox(),
				new LinkedIn(), new AgentRunner(runs, clock), runs, verifier, new SendWindow(settings.outreach(), clock),
				settings.linkedin(), clock, length -> {
				});
	}

	/** Its constructor is not public, so Spring calls it. */
	private AgentRuns runs(Clock clock) {
		DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
		beans.registerSingleton("jdbcClient", jdbcClient);
		beans.registerSingleton("jsonMapper", JsonMapper.shared());
		beans.registerSingleton("clock", clock);
		beans.registerSingleton("publisher", publisher);
		return (AgentRuns) beans.autowire(AgentRuns.class, AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR, false);
	}

	private Delivery deliver(String text) throws AgentStoppedException {
		delivered.add(text);
		return behaviour.deliver();
	}

	private class Mailbox implements MailSender {

		@Override
		public boolean connected() {
			return mailConnected;
		}

		@Override
		public String send(String to, String subject, String text) throws MailException {
			try {
				return switch (deliver(text)) {
					case Delivery.Sent sent -> sent.conversation();
					case Delivery.NotSent refused -> throw new MailException(MailException.Kind.REFUSED, refused.reason());
					case Delivery.Unclear unclear -> throw new MailException(MailException.Kind.UNCLEAR, unclear.reason());
				};
			}
			catch (AgentStoppedException ex) {
				throw new MailException(MailException.Kind.NOT_NOW, ex.getMessage());
			}
		}

		@Override
		public Optional<Reply> findReply(String conversationId) {
			return Optional.empty();
		}

	}

	private class LinkedIn implements LinkedInMessenger {

		@Override
		public boolean enabled() {
			return true;
		}

		@Override
		public Delivery invite(Contact contact, String note, Progress progress) throws AgentStoppedException {
			return deliver(note);
		}

		@Override
		public Delivery message(Contact contact, String text, Progress progress) throws AgentStoppedException {
			return deliver(text);
		}

	}

}
