package com.jobhuntagent.app.profile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.jobhuntagent.app.profile.KeywordBank.Skill;
import com.jobhuntagent.app.profile.ProfileFacts.Employer;
import com.jobhuntagent.app.profile.ProfileFacts.Position;
import com.jobhuntagent.app.profile.ProfileFacts.ProofPoint;
import jakarta.validation.Validator;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

import org.springframework.stereotype.Component;

/** Reads and checks the two profile files. It never writes to their folder. */
@Component
class ProfileLoader {

	static final String FACTS_FILE = "profile-facts.yaml";

	static final String KEYWORDS_FILE = "keyword-bank.yaml";

	// Stricter than the web mapper: a mistyped key is an error, and so is an unquoted "no" or
	// "2.0" where text is expected, because YAML has already turned it into something else.
	private static final JsonMapper MAPPER = JsonMapper.builder()
		.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.withCoercionConfig(LogicalType.Textual,
				config -> config.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail)
					.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
					.setCoercion(CoercionInputShape.Float, CoercionAction.Fail))
		.build();

	private final Validator validator;

	ProfileLoader(Validator validator) {
		this.validator = validator;
	}

	CandidateProfile load(String configDir) {
		if (configDir == null || configDir.isBlank()) {
			throw new InvalidProfileException("PROFILE_CONFIG_DIR is not set");
		}
		Path folder = Path.of(configDir).toAbsolutePath().normalize();
		ProfileFacts facts = read(folder.resolve(FACTS_FILE), ProfileFacts.class);
		KeywordBank bank = read(folder.resolve(KEYWORDS_FILE), KeywordBank.class);

		List<String> problems = new ArrayList<>();
		problems.addAll(violations(FACTS_FILE, facts));
		problems.addAll(violations(KEYWORDS_FILE, bank));
		// The checks below rely on required values being there.
		if (problems.isEmpty()) {
			checkEmployers(facts, problems);
			Set<String> skillNames = checkSkills(bank, problems);
			checkProofPoints(facts, skillNames, problems);
		}
		if (!problems.isEmpty()) {
			throw new InvalidProfileException(problems);
		}
		return CandidateProfile.of(facts, bank);
	}

	private static <T> T read(Path file, Class<T> type) {
		if (!Files.isRegularFile(file)) {
			throw new InvalidProfileException("File not found: " + file);
		}
		LoaderOptions options = new LoaderOptions();
		options.setAllowDuplicateKeys(false);
		try (InputStream in = Files.newInputStream(file)) {
			// SafeConstructor builds only plain maps, lists and scalars, never classes named in the file.
			Object content = new Yaml(new SafeConstructor(options)).load(in);
			if (content == null) {
				throw new InvalidProfileException(file.getFileName() + ": the file is empty");
			}
			return MAPPER.convertValue(content, type);
		}
		catch (IOException | YAMLException | JacksonException ex) {
			throw new InvalidProfileException(file.getFileName() + ": " + ex.getMessage());
		}
	}

	private <T> List<String> violations(String file, T content) {
		return validator.validate(content)
			.stream()
			.map(violation -> file + ": " + violation.getPropertyPath() + " " + violation.getMessage())
			.sorted()
			.toList();
	}

	private static void checkEmployers(ProfileFacts facts, List<String> problems) {
		Set<String> ids = new HashSet<>();
		for (Employer employer : facts.employers()) {
			if (!ids.add(employer.id())) {
				problems.add(FACTS_FILE + ": employer id '" + employer.id() + "' is used twice");
			}
			for (Position position : employer.positions()) {
				if (position.end() != null && position.end().isBefore(position.start())) {
					problems.add(FACTS_FILE + ": '" + position.title() + "' at '" + employer.id()
							+ "' ends before it starts");
				}
			}
		}
	}

	/** Every term must point to one skill only, or a keyword match would be ambiguous. */
	private static Set<String> checkSkills(KeywordBank bank, List<String> problems) {
		Map<String, String> skillByTerm = new HashMap<>();
		Set<String> names = new HashSet<>();
		for (Skill skill : bank.skills()) {
			names.add(skill.name());
			List<String> terms = new ArrayList<>(skill.synonyms());
			terms.addFirst(skill.name());
			for (String term : terms) {
				String other = skillByTerm.putIfAbsent(term.strip().toLowerCase(Locale.ROOT), skill.name());
				if (other != null) {
					problems.add(KEYWORDS_FILE + ": '" + term + "' is listed twice (under '" + other + "' and '"
							+ skill.name() + "')");
				}
			}
		}
		return names;
	}

	private static void checkProofPoints(ProfileFacts facts, Set<String> skillNames, List<String> problems) {
		Set<String> employerIds = new HashSet<>();
		facts.employers().forEach(employer -> employerIds.add(employer.id()));
		Set<String> ids = new HashSet<>();
		for (ProofPoint proofPoint : facts.proofPoints()) {
			String prefix = FACTS_FILE + ": proof point '" + proofPoint.id() + "' ";
			if (!ids.add(proofPoint.id())) {
				problems.add(prefix + "is listed twice");
			}
			if (!employerIds.contains(proofPoint.employer())) {
				problems.add(prefix + "names the unknown employer '" + proofPoint.employer() + "'");
			}
			for (String skill : proofPoint.skills()) {
				if (!skillNames.contains(skill)) {
					problems.add(prefix + "names the skill '" + skill + "', which is not in " + KEYWORDS_FILE);
				}
			}
		}
	}

}
