package com.jobhuntagent.app.profile;

import com.jobhuntagent.app.settings.PathSettings;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ProfileConfig {

	/** A singleton bean is created at startup, so invalid files stop the application there. */
	@Bean
	CandidateProfile candidateProfile(PathSettings paths, ProfileLoader loader) {
		return loader.load(paths.profileFolder());
	}

	@Bean
	ProfileText profileText(CandidateProfile profile) {
		return ProfileText.of(profile);
	}

	@Bean
	SkillNames skillNames(CandidateProfile profile) {
		return SkillNames.of(profile);
	}

}
