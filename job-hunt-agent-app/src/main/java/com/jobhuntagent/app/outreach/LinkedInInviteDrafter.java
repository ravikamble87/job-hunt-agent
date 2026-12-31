package com.jobhuntagent.app.outreach;

import com.jobhuntagent.app.answers.CandidateFacts;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.settings.OutreachSettings;
import com.jobhuntagent.app.verify.VerifiedWork;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.AgentType;

import org.springframework.stereotype.Component;

/** The note that goes with an invitation to connect. LinkedIn allows only a few words. */
@Component
class LinkedInInviteDrafter extends ModelDrafter {

	private final int most;

	LinkedInInviteDrafter(VerifiedWork work, CandidateFacts facts, OutreachSettings settings, LinkedInSettings linkedin) {
		super(work, facts, settings, AgentType.INVITE_DRAFTER);
		this.most = linkedin.connectionNoteMaxChars();
	}

	@Override
	public ActionType type() {
		return ActionType.LINKEDIN_INVITE;
	}

	@Override
	int limit() {
		return most;
	}

	@Override
	String kind() {
		return "a short note for a LinkedIn invitation";
	}

}
