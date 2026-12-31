package com.jobhuntagent.app.verify;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** A check that needs no model. Returns what is wrong, as a sentence that a model can act on, or nothing. */
public interface Rule {

	Optional<String> problem(String text);

	static Rule notBlank() {
		return text -> when(text == null || text.isBlank(), "The text is empty.");
	}

	static Rule atMost(int characters) {
		return text -> when(text.length() > characters,
				"The text has " + text.length() + " characters; at most " + characters + " are allowed.");
	}

	/** Such as "[Name]" or "{company}", which models leave for somebody to fill in. */
	static Rule noPlaceholders() {
		Pattern placeholder = Pattern.compile("\\[[^\\]\\n]{1,40}\\]|\\{[^}\\n]{1,40}\\}|<[a-zA-Z][^>\\n]{0,40}>|\\bX{2,}\\b");
		return text -> when(placeholder.matcher(text).find(), "The text has a placeholder that nobody filled in.");
	}

	/** The phrases the user forbade, in any case and with any punctuation between the words. */
	static Rule neverClaims(List<String> phrases) {
		return text -> {
			String words = " " + words(text) + " ";
			return phrases.stream()
				.filter(phrase -> !words(phrase).isEmpty() && words.contains(" " + words(phrase) + " "))
				.findFirst()
				.map(phrase -> "The text says \"" + phrase + "\", which must never be claimed.");
		};
	}

	/** A number that is in none of the sources was made up. */
	static Rule onlyNumbersFrom(String... sources) {
		Set<String> known = new HashSet<>();
		for (String source : sources) {
			known.addAll(numbers(source));
		}
		return text -> {
			Set<String> invented = numbers(text);
			invented.removeAll(known);
			return when(!invented.isEmpty(), "These numbers are not in the facts: " + String.join(", ", invented) + ".");
		};
	}

	static Rule mentions(String what) {
		return text -> when(!words(text).contains(words(what)), "The text does not mention \"" + what + "\".");
	}

	/** For the result of something that is no text. */
	static Rule holds(boolean condition, String otherwise) {
		return text -> when(!condition, otherwise);
	}

	private static Optional<String> when(boolean wrong, String problem) {
		return wrong ? Optional.of(problem) : Optional.empty();
	}

	private static String words(String text) {
		return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
	}

	private static Set<String> numbers(String text) {
		return (text == null) ? new HashSet<>()
				: Pattern.compile("\\d+").matcher(text).results().map(MatchResult::group).collect(Collectors.toSet());
	}

}
