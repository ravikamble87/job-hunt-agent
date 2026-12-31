package com.jobhuntagent.app.sweep;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jobhuntagent.app.profile.SkillNames;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.ScoringSettings;
import com.jobhuntagent.app.settings.ScoringSettings.Criterion;
import com.jobhuntagent.domain.ScoredBy;

import org.springframework.stereotype.Component;

/** Looks for the words of the settings. Free, instant, and the same every time. */
@Component
class RuleJobScorer implements JobMatchScorer {

	/** The most a job can get without the words of a required criterion. */
	private static final int WITHOUT_REQUIRED = 3;

	private static final Pattern YEARS = Pattern.compile("(\\d{1,2})\\s*(?:-|\u2013|to)\\s*(\\d{1,2})|(\\d{1,2})\\s*\\+?");

	private record Word(String text, Pattern pattern) {
	}

	private record Rule(Criterion criterion, List<Word> words) {
	}

	private final List<Rule> rules;

	private final int experienceYears;

	RuleJobScorer(ScoringSettings settings, SkillNames skills) {
		this.experienceYears = settings.experienceYears();
		this.rules = settings.criteria()
			.stream()
			.map(criterion -> new Rule(criterion,
					criterion.words().stream().map(word -> new Word(word, pattern(skills.spellingsOf(word)))).toList()))
			.toList();
	}

	@Override
	public JobScore score(FoundJob job, RunEvents events) {
		String everything = String.join("\n", job.title(), job.company(),
				(job.description() != null) ? job.description() : "");
		List<String> reasons = new ArrayList<>();
		int points = 0;
		boolean requiredMissing = false;
		for (Rule rule : rules) {
			Criterion criterion = rule.criterion();
			String text = criterion.titleOnly() ? job.title() : everything;
			List<String> found = rule.words()
				.stream()
				.filter(word -> word.pattern().matcher(text).find())
				.map(Word::text)
				.toList();
			int earned = criterion.pointsFor(found.size());
			points += earned;
			if (earned > 0) {
				reasons.add("+" + earned + " " + criterion.name() + ": " + String.join(", ", found));
			}
			else if (criterion.required()) {
				requiredMissing = true;
				reasons.add("nothing about " + criterion.name() + ", so at most " + WITHOUT_REQUIRED);
			}
		}
		int penalty = experiencePenalty(job.experience());
		if (penalty > 0) {
			points -= penalty;
			reasons.add("-" + penalty + " asks for " + job.experience().strip() + " of experience");
		}
		if (requiredMissing) {
			points = Math.min(points, WITHOUT_REQUIRED);
		}
		return new JobScore(Math.clamp(points, 0, 10), reasons, ScoredBy.RULES);
	}

	/** Two years outside of the range is still worth a try; further away it is another kind of job. */
	private int experiencePenalty(String experience) {
		Matcher years = (experience != null) ? YEARS.matcher(experience) : null;
		if (years == null || !years.find()) {
			return 0;
		}
		boolean range = years.group(1) != null;
		int from = Integer.parseInt(range ? years.group(1) : years.group(3));
		int to = range ? Integer.parseInt(years.group(2)) : Integer.MAX_VALUE;
		int distance = Math.max(0, Math.max(from - experienceYears, experienceYears - to));
		return (distance == 0) ? 0 : (distance <= 2) ? 1 : (distance <= 5) ? 2 : 3;
	}

	/** Whole words only: "Java" is not in "JavaScript", and "Lead" is not in "leading". */
	private static Pattern pattern(List<String> spellings) {
		String any = String.join("|", spellings.stream().map(Pattern::quote).toList());
		return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + any + ")(?![\\p{L}\\p{N}+#])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

}
