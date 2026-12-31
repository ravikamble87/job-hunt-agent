package com.jobhuntagent.app.outreach;

class LinkedInMessageDrafterContractTest extends OutreachDrafterContractTest {

	@Override
	OutreachDrafter drafter(FakeWork work) {
		return new LinkedInMessageDrafter(work.work, FACTS, SETTINGS);
	}

	@Override
	int limit() {
		return 700;
	}

}
