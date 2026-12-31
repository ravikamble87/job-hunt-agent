package com.jobhuntagent.app.settings;

import java.nio.file.Path;

import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code privateFolder} is absolute or relative to the working directory of the app; all other
 * paths are absolute or relative to that folder. Use the methods, which resolve them.
 */
public record PathSettings(@DefaultValue("private") @NotBlank String privateFolder,
		@DefaultValue("input/trackers/Job_Search_Tracker.xlsx") @NotBlank String tracker,
		@DefaultValue("input/AI accelerators") @NotBlank String accelerators,
		@DefaultValue("input/resume.pdf") @NotBlank String resume,
		@DefaultValue("input/candidate-answers.yaml") @NotBlank String candidateAnswers,
		@DefaultValue("input") @NotBlank String profile, @DefaultValue("output") @NotBlank String output,
		@DefaultValue("agent-work") @NotBlank String agentWork,
		@DefaultValue("browser-profile") @NotBlank String browserProfile, String appliedLists) {

	public Path trackerFile() {
		return resolve(tracker);
	}

	public Path resumeFile() {
		return resolve(resume);
	}

	/** The folder with the prompts called AI Accelerators. */
	public Path acceleratorsFolder() {
		return resolve(accelerators);
	}

	/** Settings and tokens. Not configurable, because the app reads its settings from here. */
	public Path configFolder() {
		return resolve("config");
	}

	public Path candidateAnswersFile() {
		return resolve(candidateAnswers);
	}

	/** The folder with profile-facts.yaml and keyword-bank.yaml. */
	public Path profileFolder() {
		return resolve(profile);
	}

	/** Where the app writes its exports and the copy of the tracker. */
	public Path outputFolder() {
		return resolve(output);
	}

	/** The working directory of AI subprocesses. */
	public Path agentWorkFolder() {
		return resolve(agentWork);
	}

	/** The profile of the browser that visits the portals. Holds sign-ins, so it is as secret as a password. */
	public Path browserProfileFolder() {
		return resolve(browserProfile);
	}

	/** Lists of applications that other tasks made, one folder per portal. Null if there are none. */
	public Path appliedListsFolder() {
		return (appliedLists == null || appliedLists.isBlank()) ? null : resolve(appliedLists);
	}

	private Path resolve(String path) {
		return Path.of(privateFolder).resolve(path).toAbsolutePath().normalize();
	}

}
