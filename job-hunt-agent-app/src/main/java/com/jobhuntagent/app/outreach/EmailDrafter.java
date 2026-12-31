package com.jobhuntagent.app.outreach;

import java.util.List;

import com.jobhuntagent.app.answers.CandidateFacts;
import com.jobhuntagent.app.settings.OutreachSettings;
import com.jobhuntagent.app.verify.VerifiedWork;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.AgentType;

import org.springframework.stereotype.Component;

/** An e-mail. It has no signature, because Gmail adds the one of the user. */
@Component
class EmailDrafter extends ModelDrafter {

	EmailDrafter(VerifiedWork work, CandidateFacts facts, OutreachSettings settings) {
		super(work, facts, settings, AgentType.EMAIL_DRAFTER);
	}

	@Override
	public ActionType type() {
		return ActionType.EMAIL;
	}

	@Override
	int limit() {
		return 1500;
	}

	@Override
	String kind() {
		return "the body of a short e-mail (about 100 to 150 words, without a subject)";
	}

	@Override
	String subject(List<OutreachJob> jobs) {
		return String.join(" / ", jobs.stream().map(job -> shortTitle(job.title())).toList()) + jobs.getFirst().atCompany();
	}

}
