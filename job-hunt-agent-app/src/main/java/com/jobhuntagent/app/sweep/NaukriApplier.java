package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import com.jobhuntagent.app.answers.ScreeningAnswers.Answer;
import com.jobhuntagent.app.answers.ScreeningAnswers.Known;
import com.jobhuntagent.app.answers.ScreeningAnswers.Unknown;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.run.RunEvents;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Naukri sends the application with the click on "Apply", or first asks questions in a chat
 * at the side. The buttons and the confirmation were seen on the live site. The chat was
 * not, so everything that is not recognized for certain ends as {@link Unclear} or is left to
 * the user.
 */
@Component
class NaukriApplier implements PortalApplier {

	/** A second button with the same id is in a bar that shows up while scrolling. */
	static final String APPLY = "#job_header #apply-button";

	static final String SIGNED_OUT = "#continue-with-google-button, #login_Layer";

	static final String ALREADY_APPLIED = "#already-applied, .already-applied";

	/** On the page "Apply Confirmation", to which the click leads. */
	static final String CONFIRMATION = ".applied-job-content";

	static final String CHAT = "[class*=chatbot_Drawer]";

	static final String CHAT_QUESTION = ".botMsg";

	static final String CHAT_TEXT = "[class*=chatbot_Drawer] [contenteditable=true]";

	static final String CHAT_SEND = "[class*=chatbot_Drawer] .sendMsg";

	/** Always there, also when nobody asks for a file. */
	private static final String CHAT_UPLOADER = ".chatbot_Uploader";

	/** The chat hides its text box with this while it offers choices. */
	private static final String HIDDEN = ".d-none";

	private static final Pattern CONFIRMED = Pattern.compile(
			"you have successfully applied|successfully applied to|application (has been |was )?(sent|submitted) successfully",
			Pattern.CASE_INSENSITIVE);

	private static final int MOST_QUESTIONS = 15;

	private static final int LOOKS = 30;

	private final Duration betweenLooks;

	@Autowired
	NaukriApplier() {
		this(Duration.ofMillis(500));
	}

	NaukriApplier(Duration betweenLooks) {
		this.betweenLooks = betweenLooks;
	}

	@Override
	public String portal() {
		return "naukri";
	}

	@Override
	public Preparation prepare(ApplyTab tab, String url) throws AgentStoppedException, InterruptedException {
		tab.load(url, NaukriAgent.JOB_DATA);
		// The page first comes as for a visitor, and scripts then fill in who is signed in.
		Document page = null;
		for (int i = 0; i < 6; i++) {
			Thread.sleep(betweenLooks);
			page = Jsoup.parse(tab.look().html());
		}
		if (page.selectFirst(SIGNED_OUT) != null) {
			throw new AgentStoppedException("You are not signed in to Naukri. Run scripts\\sign-in.ps1 once, then try again.");
		}
		if (page.selectFirst(ALREADY_APPLIED) != null) {
			return new Applied();
		}
		if (page.selectFirst("#company-site-button") != null) {
			return new LeftToUser("One applies on the website of the company.");
		}
		if (page.select(APPLY).size() == 1) {
			return new Ready();
		}
		if (page.selectFirst(NaukriAgent.JOB_DATA) == null) {
			return new LeftToUser("The job is not there any more.");
		}
		// The next job would most likely look the same, so it is better to stop than to visit them all.
		tab.keepPage();
		throw new AgentStoppedException("I see the job, but no button to apply that I know. I kept the page, so that this "
				+ "can be repaired. Nothing was sent. If the job is closed, take its tick away.");
	}

	@Override
	public Result submit(ApplyTab tab, String url, Function<ScreeningQuestion, Answer> answers, RunEvents events)
			throws AgentStoppedException, InterruptedException {
		if (confirmed(Jsoup.parse(tab.look().html()))) {
			return new LeftToUser("The page speaks of an application already, so I could not tell whether mine was sent.");
		}
		tab.click(APPLY);
		int seen = 0;
		List<String> answered = List.of();
		for (int i = 0; i <= MOST_QUESTIONS; i++) {
			int before = seen;
			List<String> old = answered;
			Optional<Document> next = await(tab, page -> confirmed(page) || page.select(CHAT_QUESTION).size() > before
					&& question(page).filter(asked -> !leftOver(asked, old)).isPresent());
			if (next.isEmpty()) {
				Document page = Jsoup.parse(tab.look().html());
				if (i == 0 && page.selectFirst(CHAT) != null) {
					tab.keepPage();
					return leave(tab, url, "It asks something in a way that I do not understand.");
				}
				// Only a question proves that nothing was sent yet; the last words of the chat can be "Thank you".
				if (page.select(CHAT_QUESTION).size() > before
						&& question(page).filter(asked -> leftOver(asked, old) && asked.text().endsWith("?")).isPresent()) {
					tab.keepPage();
					return leave(tab, url, "It asks a second question with the same choices, and I cannot tell whether they are new.");
				}
				return checkAgain(tab, url, "Naukri did not say whether the application was sent.");
			}
			if (confirmed(next.get())) {
				return new Applied();
			}
			seen = next.get().select(CHAT_QUESTION).size();
			ScreeningQuestion question = question(next.get()).orElseThrow();
			switch (answers.apply(question)) {
				case Unknown unknown -> {
					events.detail("I do not know the answer to a question.",
							Map.of("question", question.text(), "why", unknown.reason()));
					return leave(tab, url, "It asks: \"" + question.text() + "\" (" + unknown.reason() + ")");
				}
				case Known known -> {
					// Before it is sent, so that the journal has it whatever happens next.
					events.detail("I answered a question.", Map.of("question", question.text(), "answer", known.value()));
					give(tab, next.get(), question, known.value());
					answered = question.options();
				}
			}
		}
		return leave(tab, url, "It asks more than " + MOST_QUESTIONS + " questions.");
	}

	/** The choices of the last question may still be there, and an answer to them would be a wrong one. */
	private static boolean leftOver(ScreeningQuestion question, List<String> answered) {
		return !answered.isEmpty() && question.options().equals(answered);
	}

	/** Empty while the chat is still writing, or if it wants something else than one answer. */
	private static Optional<ScreeningQuestion> question(Document page) {
		Element last = page.select(CHAT_QUESTION).last();
		if (last == null || page.selectFirst(CHAT) == null || last.text().isBlank()) {
			return Optional.empty();
		}
		String text = last.text().strip();
		Elements choices = page.select(CHAT + " input[type=radio]");
		boolean typed = page.select(CHAT_TEXT).stream().anyMatch(box -> box.closest(HIDDEN) == null);
		boolean other = !page.select(CHAT + " input:not([type=radio]):not([type=hidden]):not(" + CHAT_UPLOADER + "), " + CHAT
				+ " select").isEmpty();
		// Choices of an earlier question may still be there; they would be mixed up.
		boolean mixed = choices.stream().map(choice -> choice.attr("name")).distinct().count() > 1;
		if (other || mixed || typed != choices.isEmpty()) {
			return Optional.empty();
		}
		if (typed) {
			return Optional.of(ScreeningQuestion.text(text));
		}
		List<String> options = new ArrayList<>();
		for (Element choice : choices) {
			label(page, choice).ifPresent(label -> options.add(label.text().strip()));
		}
		// An option that cannot be read could be the right one.
		return (options.size() == choices.size()) ? Optional.of(ScreeningQuestion.choice(text, options)) : Optional.empty();
	}

	private static Optional<Element> label(Document page, Element choice) {
		return page.select(CHAT + " label[for]").stream().filter(label -> label.attr("for").equals(choice.id())).findFirst();
	}

	private static void give(ApplyTab tab, Document page, ScreeningQuestion question, String answer)
			throws AgentStoppedException, InterruptedException {
		if (question.kind() == ScreeningQuestion.Kind.CHOICE) {
			String id = page.select(CHAT + " input[type=radio]")
				.stream()
				.filter(choice -> label(page, choice).filter(label -> label.text().strip().equals(answer)).isPresent())
				.map(Element::id)
				.findFirst()
				.orElseThrow();
			tab.click(CHAT + " label[for=\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\"]");
		}
		else {
			tab.type(CHAT_TEXT, answer);
		}
		tab.click(CHAT_SEND);
	}

	private static boolean confirmed(Document page) {
		// Not inside the chat, which says things like "answer to successfully apply".
		Document outside = page.clone();
		outside.select(CHAT).remove();
		outside.select("script, style").remove();
		return outside.selectFirst(ALREADY_APPLIED) != null
				|| outside.select(CONFIRMATION).stream().anyMatch(part -> part.text().strip().startsWith("Applied to"))
				|| CONFIRMED.matcher(outside.text()).find();
	}

	/** Leaves the chat. Nothing was sent only if the page still offers to apply. */
	private Result leave(ApplyTab tab, String url, String reason) throws AgentStoppedException, InterruptedException {
		return switch (prepare(tab, url)) {
			case Ready ready -> new LeftToUser(reason);
			case Applied applied -> applied;
			case LeftToUser other -> new Unclear(reason + " Afterwards the page looked different.");
		};
	}

	/** The button to apply can be there for a while after the click, so it proves nothing here. */
	private Result checkAgain(ApplyTab tab, String url, String reason) throws AgentStoppedException, InterruptedException {
		tab.keepPage();
		return (prepare(tab, url) instanceof Applied applied) ? applied : new Unclear(reason);
	}

	private Optional<Document> await(ApplyTab tab, Predicate<Document> expected)
			throws AgentStoppedException, InterruptedException {
		for (int i = 0; i < LOOKS; i++) {
			Document page = Jsoup.parse(tab.look().html());
			if (expected.test(page)) {
				return Optional.of(page);
			}
			Thread.sleep(betweenLooks);
		}
		return Optional.empty();
	}

}
