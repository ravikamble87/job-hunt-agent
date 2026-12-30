package com.jobhuntagent.app.settings;

import java.nio.file.Path;

import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code privateFolder} is absolute or relative to the working directory of the app; all other
 * paths are absolute or relative to that folder. Use the methods, which resolve them.
 */
public record PathSettings(@DefaultValue("private") @NotBlank String privateFolder,
		@DefaultValue("trackers/tracker.xlsx") @NotBlank String tracker,
		@DefaultValue("accelerators") @NotBlank String accelerators,
		@DefaultValue("resume/resume.pdf") @NotBlank String resume,
		@DefaultValue("candidate-answers.yaml") @NotBlank String candidateAnswers,
		@DefaultValue(".") @NotBlank String profile, @DefaultValue("output") @NotBlank String output,
		@DefaultValue("agent-work") @NotBlank String agentWork,
		@DefaultValue("chrome-profile") @NotBlank String chromeProfile, String appliedLists) {

	public Path trackerFile() {
		return resolve(tracker);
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
	public Path chromeProfileFolder() {
		return resolve(chromeProfile);
	}

	/** Lists of applications that other tasks made, one folder per portal. Null if there are none. */
	public Path appliedListsFolder() {
		return (appliedLists == null || appliedLists.isBlank()) ? null : resolve(appliedLists);
	}

	private Path resolve(String path) {
		return Path.of(privateFolder).resolve(path).toAbsolutePath().normalize();
	}

}
