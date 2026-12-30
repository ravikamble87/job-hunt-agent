package com.jobhuntagent.app.answers;

import java.nio.file.Files;
import java.nio.file.Path;

import com.jobhuntagent.app.profile.SkillNames;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PathSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AnswersConfig {

	private static final Logger log = LoggerFactory.getLogger(AnswersConfig.class);

	/** The app also works without the file: every job with a question is then left to the user. */
	@Bean
	ScreeningAnswers screeningAnswers(PathSettings paths, JobHuntSettings settings, SkillNames skillNames) {
		Path file = paths.candidateAnswersFile();
		if (!Files.exists(file)) {
			log.warn("{} not found: no screening question will be answered", file.getFileName());
			return new ScreeningAnswers(CandidateAnswers.NONE, skillNames);
		}
		CandidateAnswers answers = CandidateAnswersLoader.load(file)
			.withDefault("identity.application_email", settings.applicationEmail());
		return new ScreeningAnswers(answers, skillNames);
	}

}
