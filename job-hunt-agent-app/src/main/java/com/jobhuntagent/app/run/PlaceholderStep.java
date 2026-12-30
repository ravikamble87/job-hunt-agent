package com.jobhuntagent.app.run;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.domain.DailyStep;

/**
 * Stands in for a step that is not built yet: tells a made-up story, so that the viewer has
 * something to show. All data is invented; this repository is public.
 */
record PlaceholderStep(DailyStep definition, Duration pause) implements Step {

	/** What the step says first, what it says next with details behind it, and how it ends. */
	private record Story(String first, String second, Map<String, ?> detail, String last) {
	}

	@Override
	public boolean placeholder() {
		return true;
	}

	@Override
	public StepResult execute(StepContext context) throws InterruptedException {
		Story story = story();
		Thread.sleep(pause);
		context.say(story.first());
		Thread.sleep(pause);
		context.detail(story.second(), story.detail());
		Thread.sleep(pause);
		context.say(story.last());
		return StepResult.complete(Map.of("placeholder", true, "example", story.detail()));
	}

	private Story story() {
		return switch (definition) {
			case CONNECTIONS -> new Story("I am knocking on the door of the pretend mailbox.",
					"The pretend mailbox and calendar both answered.",
					Map.of("mailbox", "reachable", "calendar", "reachable"), "Everything is plugged in. We can start.");
			case STATUS_CHECK -> new Story("I am opening the pretend mailbox.", "I found 3 example emails.",
					Map.of("emails", List.of("Example Company A: invitation to a talk", "Example Company B: a question",
							"Example Company C: not this time")),
					"One of them is good news!");
			case ACTIVE_PROCESSES -> new Story("I am looking at the 2 example companies you are talking to.",
					"Example Company A would like to talk to you on Tuesday.",
					Map.of("company", "Example Company A", "next", "First talk", "day", "Tuesday"),
					"Example Company B is still thinking. We wait.");
			case ACCELERATORS_1_AND_9 -> new Story("I am looking for example companies that may need help soon.",
					"I found 2 new example companies.",
					Map.of("companies", List.of("Example Company D", "Example Company E"), "searched", 12),
					"One of them lets people work from home.");
			case DEEP_RESEARCH -> new Story("I am reading about Example Company D.",
					"Example Company D is growing and builds a new team.",
					Map.of("company", "Example Company D", "pagesRead", 4, "reason", "It opened a new example office"),
					"I wrote a short summary for you.");
			case CONTACTS -> new Story("I am looking for the person who leads the new team.",
					"I found 1 example person.", Map.of("person", "Example Person", "role", "Head of Examples"),
					"We could say hello to them, if you like.");
			case DEDUPE -> new Story("I am comparing the new things with the things we already have.",
					"Example Company E was on the list already.", Map.of("compared", 6, "removed", 1),
					"Now everything is on the list only once.");
			case NEXT_STEPS -> new Story("I am writing down what you could do next.", "I have 2 ideas for you.",
					Map.of("ideas", List.of("Get ready for the talk with Example Company A",
							"Say hello to Example Person at Example Company D")),
					"I have not sent anything. You decide!");
		};
	}

}
