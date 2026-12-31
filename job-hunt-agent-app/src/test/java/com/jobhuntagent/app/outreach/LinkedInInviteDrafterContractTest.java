package com.jobhuntagent.app.outreach;

import com.jobhuntagent.app.settings.LinkedInSettings;class LinkedInInviteDrafterContractTest extends OutreachDrafterContractTest {

	@Override
	OutreachDrafter drafter(FakeWork work) {
		return new LinkedInInviteDrafter(work.work, FACTS, SETTINGS, new LinkedInSettings("x", 24, 30, 5, 250, 5, 5, 45, 120, 5));
	}

	@Override
	int limit() {
		return 250;
	}

}
