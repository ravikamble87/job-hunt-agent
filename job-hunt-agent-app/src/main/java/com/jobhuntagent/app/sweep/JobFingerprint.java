package com.jobhuntagent.app.sweep;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Tells whether two postings are the same job: company, title and city, without the ways in
 * which portals write them differently. Readable text and not a hash, so that a wrong match
 * can be understood by looking at it.
 */
public record JobFingerprint(String value) {

	/** Dropped only at the end of a company name, where they say nothing about which company it is. */
	private static final Set<String> COMPANY_ENDINGS = Set.of("pvt", "private", "ltd", "limited", "llp", "llc", "inc",
			"incorporated", "corp", "corporation", "co", "company", "plc", "gmbh", "india");

	/** Not "lead", "principal" or "architect": these are different jobs. */
	private static final Set<String> TITLE_NOISE = Set.of("senior", "sr", "junior", "jr", "i", "ii", "iii", "iv",
			"urgent", "urgently", "hiring", "opening", "immediate", "joiner", "joiners", "for", "and", "the", "a", "an",
			"with", "in", "of");

	private static final Set<String> LOCATION_NOISE = Set.of("hybrid", "onsite", "office", "on", "site",
			"multiple", "various", "locations", "location", "not", "stated", "listed", "india", "east", "west", "north", "south",
			"urban");

	private static final Map<String, String> CITY_NAMES = Map.of("bangalore", "bengaluru", "bombay", "mumbai", "gurgaon",
			"gurugram", "madras", "chennai", "calcutta", "kolkata", "new delhi", "delhi", "poona", "pune",
			"work from home", "remote", "wfh", "remote");

	static JobFingerprint of(String company, String title, String location) {
		return new JobFingerprint(company(company) + "|" + title(title) + "|" + city(location));
	}

	/** Also used alone, to recognize two jobs of one company. */
	public static String company(String company) {
		// Brackets hold a department or a former name; without anything else they are the name.
		List<String> words = words(withoutBrackets(company));
		if (words.isEmpty()) {
			words = words(company);
		}
		int end = words.size();
		// The first word always stays, so that a company called "India Co" is not empty.
		while (end > 1 && COMPANY_ENDINGS.contains(words.get(end - 1))) {
			end--;
		}
		return String.join(" ", words.subList(0, end));
	}

	/** Sorted, because "Java Technical Lead" and "Technical Lead - Java" are the same job. */
	private static String title(String title) {
		// Without this, C++ and C# would both become "c".
		String text = title.toLowerCase(Locale.ROOT)
			.replace("c++", " cpp ")
			.replace("c#", " csharp ")
			.replace(".net", " dotnet ");
		List<String> words = words(text);
		Set<String> telling = new TreeSet<>(words);
		telling.removeAll(TITLE_NOISE);
		return String.join(" ", telling.isEmpty() ? new TreeSet<>(words) : telling);
	}

	/** The first city named; "Hybrid - Pune (Kharadi), Mumbai" is Pune. */
	private static String city(String location) {
		if (location == null) {
			return "";
		}
		return Arrays.stream(withoutBrackets(location).split("[,/|;&]| - | and "))
			.map(JobFingerprint::words)
			.map(ArrayList::new)
			.peek(words -> words.removeAll(LOCATION_NOISE))
			.filter(words -> !words.isEmpty())
			.map(words -> String.join(" ", words))
			.map(city -> CITY_NAMES.getOrDefault(city, city))
			.findFirst()
			.orElse("");
	}

	private static String withoutBrackets(String text) {
		return text.replaceAll("\\([^)]*\\)?", " ");
	}

	private static List<String> words(String text) {
		String plain = Normalizer.normalize(text, Normalizer.Form.NFKD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			// "Pvt.Ltd." has to become two words, but "Moody's" and "L.L.P." one each.
			.replaceAll("['\u2019]", "")
			.replaceAll("\\b(\\p{L})\\.(?=\\p{L}\\b)", "$1")
			.replaceAll("[^\\p{L}\\p{N}]+", " ")
			.strip();
		return plain.isEmpty() ? List.of() : List.of(plain.split(" "));
	}

}
