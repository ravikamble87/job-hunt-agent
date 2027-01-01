package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.jobhuntagent.app.answers.ScreeningAnswers.Answer;
import com.jobhuntagent.app.answers.ScreeningAnswers.Known;
import com.jobhuntagent.app.answers.ScreeningAnswers.Unknown;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.sweep.PortalApplier.Applied;
import com.jobhuntagent.app.sweep.PortalApplier.LeftToUser;
import com.jobhuntagent.app.sweep.PortalApplier.Ready;
import com.jobhuntagent.app.sweep.PortalApplier.Unclear;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link PortalApplier} has to do. The pages are invented. */
abstract class PortalApplierContractTest {

	static final String URL = "https://www.portal.example.com/job-1";

	final RunEvents events = Mockito.mock(RunEvents.class);

	final List<String> asked = new ArrayList<>();

	abstract PortalApplier applier();

	/** The page of a job that can be applied to, for a user who is signed in. */
	abstract String jobPage();

	abstract String jobPageSignedOut();

	abstract String jobPageAlreadyApplied();

	abstract String confirmation();

	/** Asks "How many years of Java do you have?" and wants a text. */
	abstract String textQuestion();

	/** Asks "Are you willing to relocate?" with the choices Yes and No. */
	abstract String choiceQuestion();

	@Test
	void preparingClicksNothing() throws Exception {
		ScriptedTab tab = new ScriptedTab(jobPage());

		assertThat(applier().prepare(tab, URL)).isEqualTo(new Ready());
		assertThat(tab.actions).isEmpty();
		assertThat(applier().prepare(new ScriptedTab(jobPageAlreadyApplied()), URL)).isEqualTo(new Applied());
		assertThat(applier().prepare(new ScriptedTab("<p>This job is closed</p>"), URL)).isInstanceOf(LeftToUser.class);
	}

	@Test
	void withoutASignInItStops() {
		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> applier().prepare(new ScriptedTab(jobPageSignedOut()), URL))
			.withMessageContaining("signed in");
	}

	@Test
	void oneClickCanBeEnough() throws Exception {
		assertThat(submit(new ScriptedTab(jobPage(), confirmation()))).isEqualTo(new Applied());
		assertThat(asked).isEmpty();
	}

	@Test
	void questionsAreAnsweredOneByOne() throws Exception {
		ScriptedTab tab = new ScriptedTab(jobPage(), textQuestion(), confirmation());
		assertThat(submit(tab)).isEqualTo(new Applied());
		assertThat(tab.typed).containsExactly("12");

		assertThat(submit(new ScriptedTab(jobPage(), choiceQuestion(), confirmation()))).isEqualTo(new Applied());
		assertThat(asked).containsExactly("How many years of Java do you have?", "Are you willing to relocate?");
	}

	@Test
	void anUnknownQuestionIsLeftToTheUserAndNothingIsTyped() throws Exception {
		ScriptedTab tab = new ScriptedTab(jobPage(), textQuestion());

		assertThat(applier().submit(tab, URL, question -> new Unknown("not in the file"), events))
			.isInstanceOfSatisfying(LeftToUser.class,
					left -> assertThat(left.reason()).contains("How many years of Java", "not in the file"));
		assertThat(tab.typed).isEmpty();
	}

	@Test
	void withoutAConfirmationNobodyKnows() throws Exception {
		ScriptedTab tab = new ScriptedTab(jobPage(), jobPage());

		assertThat(submit(tab)).isInstanceOf(Unclear.class);
		assertThat(tab.kept).isTrue();
	}

	PortalApplier.Result submit(ScriptedTab tab) throws Exception {
		Function<ScreeningQuestion, Answer> answers = question -> {
			asked.add(question.text());
			return new Known((question.kind() == ScreeningQuestion.Kind.CHOICE) ? "Yes" : "12");
		};
		return applier().submit(tab, URL, answers, events);
	}

	/** Shows the next page after each click that sends something; loading goes back to the first one. */
	static class ScriptedTab implements ApplyTab {

		final List<String> actions = new ArrayList<>();

		final List<String> typed = new ArrayList<>();

		final List<String> uploaded = new ArrayList<>();

		boolean kept;

		private final List<String> pages;

		private int current;

		ScriptedTab(String... pages) {
			this.pages = List.of(pages);
		}

		@Override
		public LoadedPage load(String url, String expected) {
			current = 0;
			return look();
		}

		@Override
		public LoadedPage scroll() {
			return look();
		}

		@Override
		public LoadedPage look() {
			return new LoadedPage(URL, pages.get(current), true);
		}

		@Override
		public void click(String selector) {
			assertThat(org.jsoup.Jsoup.parse(pages.get(current)).select(selector)).hasSize(1);
			actions.add(selector);
			if (!selector.contains("label")) {
				current = Math.min(current + 1, pages.size() - 1);
			}
		}

		@Override
		public void clickButton(String words) {
			assertThat(GeneralApplier.buttons(org.jsoup.Jsoup.parse(pages.get(current)), words)).hasSize(1);
			actions.add(words);
			current = Math.min(current + 1, pages.size() - 1);
		}

		/** Invented pages hide a button with the attribute "hidden". */
		@Override
		public int visibleButtons(String words) {
			return (int) GeneralApplier.buttons(org.jsoup.Jsoup.parse(pages.get(current)), words)
				.stream()
				.filter(button -> !button.hasAttr("hidden"))
				.count();
		}

		@Override
		public void upload(String selector, java.nio.file.Path file) {
			assertThat(org.jsoup.Jsoup.parse(pages.get(current)).select(selector)).hasSize(1);
			uploaded.add(file.getFileName().toString());
			current = Math.min(current + 1, pages.size() - 1);
		}

		@Override
		public void uploadWithButton(String words, java.nio.file.Path file) {
			clickButton(words);
			uploaded.add(file.getFileName().toString());
		}

		@Override
		public void type(String selector, String text) {
			assertThat(org.jsoup.Jsoup.parse(pages.get(current)).select(selector)).hasSize(1);
			typed.add(text);
		}

		@Override
		public void keepPage() {
			kept = true;
		}

		@Override
		public void close() {
		}

	}

}
