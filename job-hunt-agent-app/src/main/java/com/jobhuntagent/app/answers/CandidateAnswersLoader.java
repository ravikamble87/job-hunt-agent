package com.jobhuntagent.app.answers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.resolver.Resolver;

/** Reads candidate-answers.yaml. Messages name the place of a problem, never the value. */
class CandidateAnswersLoader {

	private static final String SKILL_YEARS = "work.skill_years";

	/** Everything the file may contain, so that a mistyped key is noticed and not ignored. */
	private static final Set<String> KNOWN = Set.of("identity.full_name", "identity.application_email", "identity.phone",
			"identity.current_city", "identity.current_state", "identity.country", "identity.linkedin_url",
			"identity.github_url", "identity.portfolio_url", "identity.date_of_birth", "work.total_experience_years",
			"work.total_experience_months", "work.currently_employed", "work.last_employer", "work.last_title",
			"work.last_working_day", "work.notice_period", "work.can_join_within_days", "work.career_break_reason",
			"work.team_lead_experience", "work.people_management_years", "work.domains",
			"compensation.current_ctc_numeric", "compensation.expected_ctc_numeric", "compensation.current_ctc_text",
			"compensation.expected_ctc_text", "compensation.salary_currency", "preferences.work_modes",
			"preferences.locations", "preferences.willing_to_relocate", "preferences.willing_to_travel",
			"preferences.shift_flexibility", "preferences.employment_types", "preferences.preferred_titles",
			"preferences.min_match_score", "eligibility.authorized_to_work_in_india",
			"eligibility.requires_visa_sponsorship_india", "eligibility.has_passport",
			"eligibility.open_to_background_check", "education.highest_degree", "education.university",
			"education.graduation_year", "education.percentage_or_cgpa", "certifications.name", "certifications.issuer",
			"certifications.date", "optional_demographics.gender", "optional_demographics.disability",
			"standard_answers.why_looking_for_change", "standard_answers.why_this_role",
			"standard_answers.summary_pitch", "standard_answers.biggest_achievement",
			"standard_answers.cover_note_signature", "rules.unknown_question", "rules.never_claim",
			"rules.outreach_tone", "rules.linkedin_note_max_chars", "resume.default_file", "resume.variants.architect",
			"resume.variants.engineering_manager", "resume.variants.ai_engineer");

	private final Map<String, List<String>> values = new LinkedHashMap<>();

	private final Map<String, Integer> skillYears = new LinkedHashMap<>();

	private final List<String> problems = new ArrayList<>();

	private CandidateAnswersLoader() {
	}

	static CandidateAnswers load(Path file) {
		CandidateAnswersLoader loader = new CandidateAnswersLoader();
		loader.read("", parse(file));
		if (!loader.problems.isEmpty()) {
			throw new InvalidAnswersException(loader.problems);
		}
		return new CandidateAnswers(loader.values, loader.skillYears);
	}

	private static Object parse(Path file) {
		LoaderOptions options = new LoaderOptions();
		options.setAllowDuplicateKeys(false);
		// YAML would turn an unquoted no into false, and a phone number into a sum of money. Here
		// everything stays the text that was written.
		Resolver onlyText = new Resolver() {

			@Override
			protected void addImplicitResolvers() {
			}

		};
		Yaml yaml = new Yaml(new SafeConstructor(options), new Representer(new DumperOptions()), new DumperOptions(),
				options, onlyText);
		try {
			return yaml.load(Files.readString(file));
		}
		catch (MarkedYAMLException ex) {
			// Not its message, which quotes the line.
			int line = (ex.getProblemMark() != null) ? ex.getProblemMark().getLine() + 1 : 0;
			throw new InvalidAnswersException(List.of("line " + line + " is not valid YAML"));
		}
		catch (YAMLException | IOException ex) {
			throw new InvalidAnswersException(List.of("the file cannot be read"));
		}
	}

	private void read(String path, Object node) {
		if (path.equals(SKILL_YEARS)) {
			readSkillYears(node);
		}
		else if (node instanceof Map<?, ?> map) {
			map.forEach((key, value) -> read(path.isEmpty() ? key.toString() : path + "." + key, value));
		}
		else if (node instanceof List<?> list && list.stream().anyMatch(Map.class::isInstance)) {
			list.forEach(entry -> read(path, entry));
		}
		else if (!KNOWN.contains(path)) {
			// A whole section without content is fine.
			if (KNOWN.stream().noneMatch(known -> known.startsWith(path + "."))) {
				problems.add("'" + path + "' is not a known key");
			}
		}
		else {
			List<?> entries = (node instanceof List<?> list) ? list : Collections.singletonList(node);
			for (Object entry : entries) {
				if (entry != null && !entry.toString().isBlank()) {
					values.computeIfAbsent(path, key -> new ArrayList<>()).add(entry.toString().strip());
				}
			}
		}
	}

	private void readSkillYears(Object node) {
		if (!(node instanceof Map<?, ?> years)) {
			problems.add("'" + SKILL_YEARS + "' has to be a list of skills with their years");
			return;
		}
		years.forEach((skill, value) -> {
			String text = (value != null) ? value.toString().strip() : "";
			if (text.matches("\\d{1,2}")) {
				skillYears.put(skill.toString().strip(), Integer.valueOf(text));
			}
			else if (!text.isEmpty()) {
				problems.add("'" + SKILL_YEARS + "." + skill + "' has to be a whole number of years");
			}
		});
	}

}
