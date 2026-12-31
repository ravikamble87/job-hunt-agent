package com.jobhuntagent.app.outreach;

import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.tracker.Exporter;
import com.jobhuntagent.app.tracker.Exporter.NotExportedException;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/** Phase 5: looks for answers, puts away what is finished, and writes the Excel file of the day. */
@Component
class ClosePhase implements PhaseWork {

	private final AgentRunner runner;

	private final MailSender mail;

	private final Replies replies;

	private final Archive archive;

	private final Exporter exporter;

	ClosePhase(AgentRunner runner, MailSender mail, Replies replies, Archive archive, Exporter exporter) {
		this.runner = runner;
		this.mail = mail;
		this.replies = replies;
		this.archive = archive;
		this.exporter = exporter;
	}

	@Override
	public Phase phase() {
		return Phase.CLOSE_AND_EXPORT;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		List<Outcome> outcomes = new ArrayList<>();
		// First, because an answer keeps a message from being closed.
		if (mail.connected()) {
			outcomes.add(runner.run(ApprovedMessageSender.GMAIL, AgentType.OUTREACH_SENDER, context.runId(),
					progress -> "I found " + replies.collect(progress) + " answers."));
		}
		outcomes.add(runner.run(AgentRunner.FILES, AgentType.EXPORTER, context.runId(), progress -> {
			Archive.Result put = archive.tidy();
			progress.events().say("I put away " + put.actions() + " actions and " + put.jobs() + " jobs.");
			try {
				return "I wrote " + exporter.export().getFileName() + ".";
			}
			catch (NotExportedException ex) {
				throw new AgentStoppedException(ex.getMessage());
			}
		}));
		return new Result(outcomes.stream().allMatch(Outcome::done),
				String.join(" ", outcomes.stream().map(Outcome::message).toList()));
	}

}
