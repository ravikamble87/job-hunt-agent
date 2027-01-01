package com.jobhuntagent.app.answers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jobhuntagent.app.answers.ScreeningQuestion.Kind;
import com.jobhuntagent.app.profile.SkillNames;

/**
 * Answers the questions of application forms, only from what the user has written down. There
 * is no model involved and nothing is guessed: whatever is not understood completely is
 * {@link Unknown}, and the job is then left to the user. A wrong answer in an application
 * cannot be taken back, a skipped job can.
 */
public class ScreeningAnswers {

	public sealed interface Answer {
	}

	/** For a CHOICE, {@code value} is one of its options, letter by letter. */
	public record Known(String value) implements Answer {
	}

	/** The reason is for the user. */
	public record Unknown(String reason) implements Answer {
	}

	/** {@code numberPath} is where the answer is if the form wants a number, or null. */
	private record Topic(Pattern question, String path, String numberPath) {
	}

	private static final String MONEY = "(ctc|salary|compensation|package)";

	private static final String OPEN_TO = "(willing|comfortable|open|ready|able|okay|ok|flexible|can you)";

	private static final List<Topic> TOPICS = List.of(
			topic("notice period|(how soon|when) (can|could|will) you (join|start)|earliest .*(join|start)|days .*to join",
					"work.notice_period", "work.can_join_within_days"),
			topic("last working (day|date)", "work.last_working_day"),
			topic("current .*" + MONEY + "|current" + MONEY, "compensation.current_ctc_text",
					"compensation.current_ctc_numeric"),
			topic("expect\\w* .*" + MONEY + "|" + MONEY + " .*expect", "compensation.expected_ctc_text",
					"compensation.expected_ctc_numeric"),
			topic(OPEN_TO + ".* relocat", "preferences.willing_to_relocate"),
			topic(OPEN_TO + ".* travel", "preferences.willing_to_travel"),
			topic(OPEN_TO + ".* (shift|shifts)\\b", "preferences.shift_flexibility"),
			topic("(authori[sz]ed|eligible|legally|right) .*work.* india", "eligibility.authorized_to_work_in_india"),
			topic("sponsorship.* india|india.* sponsorship", "eligibility.requires_visa_sponsorship_india"),
			topic("(have|hold) .*passport", "eligibility.has_passport"),
			topic(OPEN_TO + ".* background (check|verification)", "eligibility.open_to_background_check"),
			topic("^are you (currently|presently) (employed|working)$", "work.currently_employed"),
			topic("^(what is )?(your )?current (city|location)$|^where are you (currently )?(based|located)$",
					"identity.current_city"),
			topic("^(what is )?(your )?(full )?name$", "identity.full_name"),
			topic("^(what is )?(your )?e ?mail( id| address)?$", "identity.application_email"),
			topic("^(what is )?(your )?(phone|mobile|contact)( number)?$", "identity.phone"),
			topic("linkedin", "identity.linkedin_url"), topic("github", "identity.github_url"),
			topic("portfolio|personal website", "identity.portfolio_url"),
			topic("date of birth|\\bdob\\b", "identity.date_of_birth"),
			topic("highest (degree|qualification|education|level of education)", "education.highest_degree"),
			topic("^(what is )?(your )?(university|college)( name)?$", "education.university"),
			topic("(graduation|passing) year|year of (graduation|passing)", "education.graduation_year",
					"education.graduation_year"),
			topic("^(what is )?(your )?(percentage|cgpa|percentage or cgpa)$", "education.percentage_or_cgpa"),
			topic("^(what is )?(your )?gender$", "optional_demographics.gender"),
			topic("disabilit", "optional_demographics.disability"),
			topic("(reason|why) .*(career )?(break|gap)", "work.career_break_reason"),
			topic("(reason|why) .*(job change|change|leaving|looking)", "standard_answers.why_looking_for_change"),
			topic("why .*(this role|this job|this position|join us|this company)", "standard_answers.why_this_role"),
			topic("(about|introduce|describe) yourself", "standard_answers.summary_pitch"),
			topic("(biggest|greatest|proudest) (achievement|accomplishment)", "standard_answers.biggest_achievement"));

	/** Words that turn a question around, or ask for something next to the topic. */
	private static final Pattern TRICKY = Pattern.compile(
			"\\b(not|without|unable|cannot|except|unless|negotiable|serving|buyout|buy out|variable|fixed|expiry|if yes|if no)\\b"
					+ "|n t\\b");

	/** What may surround the skill in a question about experience. Any other word makes it unclear. */
	private static final Set<String> EXPERIENCE_WORDS = Set.of("how", "many", "much", "years", "year", "yrs", "of", "do",
			"you", "have", "in", "with", "on", "using", "experience", "experienced", "exp", "total", "overall", "work",
			"working", "professional", "hands", "the", "a", "an", "and", "or", "what", "is", "are", "your", "at", "least",
			"minimum", "more", "than", "over", "any", "worked", "used", "number", "please", "mention", "enter", "domain",
			"industry", "s", "it", "i");

	private static final List<String> MANAGEMENT = List.of("people management", "team management", "managing people",
			"managing teams", "managing a team", "team handling");

	private static final Pattern MODES = Pattern
		.compile("work from office|working from office|onsite|on site|in office|hybrid|remote|remotely|work from home|wfh|wfo");

	private final CandidateAnswers answers;

	/** Skills and domains by the words to look for; the longest first, so "Spring Boot" is not taken for "Spring". */
	private final Map<String, Integer> yearsByWords;

	ScreeningAnswers(CandidateAnswers answers, SkillNames skillNames) {
		this.answers = answers;
		Map<String, Integer> years = new LinkedHashMap<>();
		// "Docker / Kubernetes: 10" speaks for both.
		answers.skillYears()
			.forEach((skills, number) -> Arrays.stream(skills.split(" / "))
				.forEach(skill -> years.put(normalize(skill), number)));
		// Then the other spellings of the keyword bank. Not "Java 21": twelve years of Java are not
		// twelve years of that version.
		Map.copyOf(years)
			.forEach((skill, number) -> skillNames.spellingsOf(skill)
				.stream()
				.map(ScreeningAnswers::normalize)
				.filter(spelling -> !spelling.matches(".*\\b\\d+\\b.*"))
				.forEach(spelling -> years.putIfAbsent(spelling, number)));
		answers.value("work.people_management_years")
			.filter(value -> value.matches("\\d{1,2}"))
			.ifPresent(value -> MANAGEMENT.forEach(words -> years.put(words, Integer.valueOf(value))));
		this.yearsByWords = new LinkedHashMap<>();
		years.keySet()
			.stream()
			.filter(words -> !words.isEmpty())
			.sorted(Comparator.comparingInt(String::length).reversed())
			.forEach(words -> this.yearsByWords.put(words, years.get(words)));
	}

	public Answer answer(ScreeningQuestion question) {
		String text = normalize(question.text());
		if (TRICKY.matcher(text).find()) {
			return new Unknown("the question is not a simple one");
		}
		List<Topic> topics = TOPICS.stream().filter(topic -> topic.question().matcher(text).find()).toList();
		if (topics.size() > 1) {
			return new Unknown("the question is about several things");
		}
		Answer answer = topics.isEmpty() ? withoutTopic(question, text) : fromTopic(question, topics.getFirst());
		return (answer instanceof Known known && claimsTooMuch(text, known.value()))
				? new Unknown("the answer would claim something from your never_claim list") : answer;
	}

	private Answer fromTopic(ScreeningQuestion question, Topic topic) {
		Optional<String> number = Optional.ofNullable(topic.numberPath()).flatMap(answers::value);
		Optional<String> text = answers.value(topic.path());
		if (question.kind() == Kind.NUMBER) {
			return number.filter(value -> value.matches("\\d+(\\.\\d+)?"))
				.<Answer>map(Known::new)
				.orElseGet(() -> new Unknown("candidate-answers.yaml has no number for it"));
		}
		if (question.kind() == Kind.CHOICE) {
			if (text.isEmpty() && topic.path().startsWith("optional_demographics.")) {
				return only(question.options()
					.stream()
					.filter(option -> normalize(option).matches(".*(prefer not|not to say|not wish|decline).*"))
					.toList());
			}
			List<String> matching = text.map(value -> optionsFor(value, question.options())).orElse(List.of());
			if (matching.isEmpty() && number.isPresent() && number.get().matches("\\d{1,4}")) {
				matching = optionsFor(Integer.parseInt(number.get()), question.options());
			}
			return only(matching);
		}
		return text.<Answer>map(value -> new Known(yesOrNo(value).orElse(value)))
			.orElseGet(() -> new Unknown("you left it empty in candidate-answers.yaml"));
	}

	private Answer withoutTopic(ScreeningQuestion question, String text) {
		if (text.matches(".*\\b(experience|experienced|worked|years|used)\\b.*")) {
			return aboutExperience(question, text);
		}
		Set<String> modes = new LinkedHashSet<>();
		Matcher mode = MODES.matcher(text);
		while (mode.find()) {
			modes.add(switch (mode.group()) {
				case "hybrid" -> "hybrid";
				case "remote", "remotely", "work from home", "wfh" -> "remote";
				default -> "onsite";
			});
		}
		if (!modes.isEmpty() && text.matches(".*\\b" + OPEN_TO + "\\b.*")) {
			List<String> accepted = answers.list("preferences.work_modes").stream().map(ScreeningAnswers::normalize).toList();
			// Not "No" otherwise: the user may not have thought of this mode.
			return accepted.containsAll(modes) ? yesNo(question, true)
					: new Unknown("this work mode is not in candidate-answers.yaml");
		}
		return new Unknown("candidate-answers.yaml has nothing about it");
	}

	/** "How many years of Java?", "Do you have experience with Kafka?", "Do you have 10+ years in banking?" */
	private Answer aboutExperience(ScreeningQuestion question, String text) {
		String rest = " " + text + " ";
		OptionalInt years = OptionalInt.empty();
		for (Map.Entry<String, Integer> skill : yearsByWords.entrySet()) {
			String words = " " + skill.getKey() + " ";
			if (rest.contains(words)) {
				rest = rest.replace(words, " , ");
				// For several skills at once only the shortest time is true for all.
				years = OptionalInt.of(Math.min(years.orElse(Integer.MAX_VALUE), skill.getValue()));
			}
		}
		boolean domain = false;
		for (String known : answers.list("work.domains")) {
			String words = " " + normalize(known) + " ";
			domain |= rest.contains(words);
			rest = rest.replace(words, " , ");
		}
		List<Integer> numbers = new ArrayList<>();
		for (String word : rest.replace(",", " ").strip().split("\\s+")) {
			if (word.matches("\\d{1,2}")) {
				numbers.add(Integer.valueOf(word));
			}
			else if (!word.isEmpty() && !EXPERIENCE_WORDS.contains(word)) {
				return new Unknown("candidate-answers.yaml has nothing about this experience");
			}
		}
		if (years.isEmpty() && !domain) {
			years = answers.value("work.total_experience_years")
				.filter(value -> value.matches("\\d{1,2}"))
				.map(value -> OptionalInt.of(Integer.parseInt(value)))
				.orElse(OptionalInt.empty());
		}
		boolean howMany = text.matches(".*\\b(how many|how much|number of|total|overall|years|yrs)\\b.*|.*experience$")
				&& !text.matches("^(do|have|are|is|does|did|can|has) .*");
		if (howMany && numbers.isEmpty() && years.isPresent() && !domain) {
			return (question.kind() == Kind.CHOICE) ? only(optionsFor(years.getAsInt(), question.options()))
					: new Known(Integer.toString(years.getAsInt()));
		}
		if (text.matches("^(do|have|are) you .*") && question.kind() != Kind.NUMBER) {
			if (numbers.isEmpty() && (domain || years.isPresent())) {
				return (domain || years.getAsInt() > 0) ? yesNo(question, true) : new Unknown("you have 0 years of it");
			}
			if (numbers.size() == 1 && years.isPresent() && !domain) {
				boolean more = text.matches(".*\\b(more than|over)\\b.*");
				return yesNo(question, more ? years.getAsInt() > numbers.getFirst() : years.getAsInt() >= numbers.getFirst());
			}
		}
		return new Unknown("the question about experience is not clear");
	}

	/** Saying yes to such a question is as wrong as writing it. */
	private boolean claimsTooMuch(String question, String answer) {
		String said = normalize(answer);
		return answers.list("rules.never_claim").stream().map(ScreeningAnswers::normalize).anyMatch(
				claim -> said.contains(claim) || (question.contains(claim) && yesOrNo(said).filter("Yes"::equals).isPresent()));
	}

	private static Answer yesNo(ScreeningQuestion question, boolean yes) {
		String value = yes ? "Yes" : "No";
		return (question.kind() == Kind.CHOICE) ? only(optionsFor(value, question.options())) : new Known(value);
	}

	private static Answer only(List<String> options) {
		return (options.size() == 1) ? new Known(options.getFirst())
				: new Unknown("none of the choices clearly fits your answer");
	}

	private static List<String> optionsFor(String value, List<String> options) {
		String wanted = normalize(yesOrNo(value).orElse(value));
		return options.stream().filter(option -> normalize(option).equals(wanted)).toList();
	}

	/** Understands "10-15 years", "15+", "More than 10", "Less than 5", "15 days or less", "1 month", "Immediate" and "Available now". */
	private static List<String> optionsFor(int number, List<String> options) {
		return options.stream().filter(option -> covers(option.toLowerCase(Locale.ROOT), number)).toList();
	}

	private static boolean covers(String option, int number) {
		if ((option.contains("immediate") || option.contains("available now")) && !option.matches(".*\\d.*")) {
			return number == 0;
		}
		int unit = option.contains("month") ? 30 : option.contains("week") ? 7 : 1;
		List<Integer> numbers = Pattern.compile("\\d{1,3}")
			.matcher(option)
			.results()
			.map(match -> Integer.parseInt(match.group()) * unit)
			.toList();
		if (numbers.size() == 2 && option.matches(".*\\d\\D*(-|\u2013|to)\\D*\\d.*")) {
			return number >= numbers.get(0) && number <= numbers.get(1);
		}
		if (numbers.size() != 1) {
			return false;
		}
		int limit = numbers.getFirst();
		if (option.matches(".*(less than|below|under).*")) {
			return number < limit;
		}
		if (option.matches(".*(or less|up to|within|at most|or fewer).*")) {
			return number <= limit;
		}
		if (option.matches(".*(more than|above|over).*")) {
			return number > limit;
		}
		if (option.matches(".*(\\d\\s*\\+|or more|at least).*")) {
			return number >= limit;
		}
		return number == limit;
	}

	private static Optional<String> yesOrNo(String value) {
		return switch (value.strip().toLowerCase(Locale.ROOT)) {
			case "yes", "y", "true" -> Optional.of("Yes");
			case "no", "n", "false" -> Optional.of("No");
			default -> Optional.empty();
		};
	}

	private static String normalize(String text) {
		return text.toLowerCase(Locale.ROOT)
			.replace("c++", "cpp")
			.replace("c#", "csharp")
			.replace(".net", "dotnet")
			.replaceAll("[^\\p{L}\\p{N}]+", " ")
			.strip();
	}

	private static Topic topic(String question, String path) {
		return topic(question, path, null);
	}

	private static Topic topic(String question, String path, String numberPath) {
		return new Topic(Pattern.compile(question), path, numberPath);
	}

}
