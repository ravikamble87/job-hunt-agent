package com.jobhuntagent.app.answers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.profile.ProfileText;
import com.jobhuntagent.app.profile.SkillNames;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.OutreachSettings;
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

	@Bean
	CandidateFacts candidateFacts(PathSettings paths, OutreachSettings outreach, ProfileText profile, SkillNames skills) {
		Path file = paths.candidateAnswersFile();
		CandidateAnswers answers = Files.exists(file) ? CandidateAnswersLoader.load(file) : CandidateAnswers.NONE;
		List<String> facts = new ArrayList<>(List.of("Background: " + outreach.background()));
		facts.add(profile.text());
		facts.add("Skills: " + String.join(", ", skills.names()));
		answers.value("standard_answers.summary_pitch").ifPresent(pitch -> facts.add("Summary: " + pitch));
		answers.value("work.notice_period").ifPresent(notice -> facts.add("Notice period: " + notice));
		return new CandidateFacts(profile.name(), String.join("\n", facts), answers.list("rules.never_claim"),
				answers.value("rules.outreach_tone").orElse("friendly, short and professional"));
	}

}
