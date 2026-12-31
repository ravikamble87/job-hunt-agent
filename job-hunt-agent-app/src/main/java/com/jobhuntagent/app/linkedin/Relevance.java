package com.jobhuntagent.app.linkedin;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.jobhuntagent.app.settings.RelevanceSettings;

import org.springframework.stereotype.Component;

/** Whether a text fits what the user looks for, by the words of the settings. */
@Component
class Relevance {

	private static final Pattern REMOTE = Pattern.compile("\\b(remote|work from home|wfh|anywhere)\\b", Pattern.CASE_INSENSITIVE);

	/** Cities that jobs are posted for in India; one of these means that the place is known. */
	private static final Pattern ANY_PLACE = Pattern.compile("\\b(remote|wfh|pune|bengaluru|bangalore|hyderabad|chennai|mumbai|delhi|"
			+ "noida|gurgaon|gurugram|kolkata|ahmedabad|kochi|coimbatore|indore|jaipur|trivandrum|onsite|usa|uk|dubai|singapore|"
			+ "germany|canada|london|new york)\\b", Pattern.CASE_INSENSITIVE);

	private final List<Pattern> stack;

	private final List<Pattern> places;

	Relevance(RelevanceSettings settings) {
		this.stack = settings.stack().stream().map(Relevance::word).toList();
		this.places = settings.locations().stream().flatMap(Relevance::spellings).toList();
	}

	List<String> stackIn(String text) {
		return stack.stream().filter(word -> word.matcher(text).find()).map(Pattern::pattern).map(Relevance::plain).toList();
	}

	/** Java is not enough of a sign by itself, but nothing of the stack is a clear no. */
	boolean fitsStack(String text) {
		return !stackIn(text).isEmpty();
	}

	/** Also true if the text names no place, because most posts do not. */
	boolean fitsPlace(String text) {
		return places.stream().anyMatch(place -> place.matcher(text).find()) || !ANY_PLACE.matcher(text).find();
	}

	private static Stream<Pattern> spellings(String place) {
		String name = place.toLowerCase(Locale.ROOT);
		if (name.startsWith("remote")) {
			return Stream.of(REMOTE);
		}
		return switch (name) {
			case "bengaluru", "bangalore" -> Stream.of(word("bengaluru"), word("bangalore"));
			case "gurugram", "gurgaon" -> Stream.of(word("gurugram"), word("gurgaon"));
			default -> Stream.of(word(place));
		};
	}

	private static Pattern word(String text) {
		return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(text) + "(?![\\p{L}\\p{N}])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	private static String plain(String pattern) {
		return pattern.replaceFirst("^.*\\\\Q", "").replaceFirst("\\\\E.*$", "");
	}

}
