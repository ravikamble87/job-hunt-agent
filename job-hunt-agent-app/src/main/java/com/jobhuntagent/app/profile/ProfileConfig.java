package com.jobhuntagent.app.profile;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ProfileConfig {

	/** A singleton bean is created at startup, so invalid files stop the application there. */
	@Bean
	CandidateProfile candidateProfile(ProfileProperties properties, ProfileLoader loader) {
		return loader.load(properties.configDir());
	}

}
