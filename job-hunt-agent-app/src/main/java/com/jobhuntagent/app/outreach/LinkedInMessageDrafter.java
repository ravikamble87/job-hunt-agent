package com.jobhuntagent.app.outreach;

import com.jobhuntagent.app.answers.CandidateFacts;
import com.jobhuntagent.app.settings.OutreachSettings;
import com.jobhuntagent.app.verify.VerifiedWork;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.AgentType;

import org.springframework.stereotype.Component;

/** A message to somebody who is connected already. */
@Component
class LinkedInMessageDrafter extends ModelDrafter {

	LinkedInMessageDrafter(VerifiedWork work, CandidateFacts facts, OutreachSettings settings) {
		super(work, facts, settings, AgentType.MESSAGE_DRAFTER);
	}

	@Override
	public ActionType type() {
		return ActionType.LINKEDIN_MESSAGE;
	}

	@Override
	int limit() {
		return 700;
	}

	@Override
	String kind() {
		return "a short LinkedIn message";
	}

}
