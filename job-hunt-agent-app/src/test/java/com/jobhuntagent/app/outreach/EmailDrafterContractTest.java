package com.jobhuntagent.app.outreach;

class EmailDrafterContractTest extends OutreachDrafterContractTest {

	@Override
	OutreachDrafter drafter(FakeWork work) {
		return new EmailDrafter(work.work, FACTS, SETTINGS);
	}

	@Override
	int limit() {
		return 1500;
	}

}
