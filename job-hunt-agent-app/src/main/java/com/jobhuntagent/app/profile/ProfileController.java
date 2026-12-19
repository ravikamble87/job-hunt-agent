package com.jobhuntagent.app.profile;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProfileController {

	private final CandidateProfile profile;

	ProfileController(CandidateProfile profile) {
		this.profile = profile;
	}

	@GetMapping("/api/profile")
	CandidateProfile profile() {
		return profile;
	}

}
