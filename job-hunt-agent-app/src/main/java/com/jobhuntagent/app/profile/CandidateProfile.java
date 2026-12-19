package com.jobhuntagent.app.profile;

import java.util.List;

import com.jobhuntagent.app.profile.KeywordBank.Skill;
import com.jobhuntagent.app.profile.ProfileFacts.Employer;
import com.jobhuntagent.app.profile.ProfileFacts.ProofPoint;

/** Both files combined, checked and read-only. Loaded once at startup. */
record CandidateProfile(String name, List<String> approvedTitles, List<Employer> employers,
		List<ProofPoint> proofPoints, List<Skill> skills) {

	static CandidateProfile of(ProfileFacts facts, KeywordBank bank) {
		return new CandidateProfile(facts.name(), facts.approvedTitles(), facts.employers(), facts.proofPoints(),
				bank.skills());
	}

}
