package com.jobhuntagent.app.profile;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** The skills of the keyword bank, for other packages: their names, and other spellings of each. */
public record SkillNames(List<String> names, Map<String, List<String>> spellings) {

	static SkillNames of(CandidateProfile profile) {
		Map<String, List<String>> spellings = new HashMap<>();
		for (KeywordBank.Skill skill : profile.skills()) {
			List<String> all = Stream.concat(Stream.of(skill.name()), skill.synonyms().stream()).toList();
			all.forEach(spelling -> spellings.put(key(spelling), all));
		}
		return new SkillNames(profile.skills().stream().map(KeywordBank.Skill::name).toList(), Map.copyOf(spellings));
	}

	/** Every spelling of the same skill, or only the word itself if it is not in the bank. */
	public List<String> spellingsOf(String word) {
		return spellings.getOrDefault(key(word), List.of(word));
	}

	private static String key(String word) {
		return word.strip().toLowerCase(Locale.ROOT);
	}

}
