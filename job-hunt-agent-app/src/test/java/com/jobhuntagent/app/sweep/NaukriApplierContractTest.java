package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.time.Duration;
import java.util.List;

import com.jobhuntagent.app.answers.ScreeningAnswers.Known;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.sweep.PortalApplier.LeftToUser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class NaukriApplierContractTest extends PortalApplierContractTest {

	private static final String JOB = "<section id='job_header'><h1>Java Lead</h1><button id='apply-button'>Apply</button>"
			+ "</section><div class='sticky'><button id='apply-button'>Apply</button></div>";

	private static final String CHAT = "<div class='chatbot_DrawerContentWrapper'><ul><li class='botMsg'>Answer to be successfully "
			+ "applied to this job.</li><li class='botMsg'>%s</li></ul>%s<div class='sendMsg'>Save</div></div>";

	private static final String CHOICES = "<input type='radio' name='q%1$s' id='Yes %1$s'><label for='Yes %1$s'>Yes</label>"
			+ "<input type='radio' name='q%1$s' id='No %1$s'><label for='No %1$s'>No</label>";

	/** What the chat looked like on 2027-01-01: with choices, the text box is hidden and the file field is there. */
	private static final String REAL_CHAT = """
			<div class='chatbot_Drawer chatbot_right'><div class='chatbot_DrawerContentWrapper'>
			<ul><li><div class='botMsg msg'>Kindly answer all the questions to successfully apply for the job.</div></li>
			<li><div class='botMsg msg'>What is your Notice Period?</div></li></ul>
			<input type='radio' id='Available now' name='radio-button'><label for='Available now'>Available now</label>
			<input type='radio' id='1 month' name='radio-button'><label for='1 month'>1 month</label>
			<input type='radio' id='1.5 month' name='radio-button'><label for='1.5 month'>1.5 month</label>
			<div class='d-none chatbot_SendMessageContainer'><div class='textArea' contenteditable='true'></div></div></div>
			<div class='send'><div class='sendMsg'>Save</div></div>
			<form><input class='chatbot_Uploader' type='file'></form></div>""";

	@Override
	PortalApplier applier() {
		return new NaukriApplier(Duration.ZERO);
	}

	@Override
	String jobPage() {
		return JOB;
	}

	@Override
	String jobPageSignedOut() {
		return JOB + "<button id='continue-with-google-button'>Continue with Google</button>";
	}

	@Override
	String jobPageAlreadyApplied() {
		return "<h1>Java Lead</h1><span id='already-applied'>Applied</span>";
	}

	@Override
	String confirmation() {
		return "<title>Apply Confirmation</title><div class='applied-job-content'><span>Applied to </span>"
				+ "<span>\"Java Lead\"</span></div>";
	}

	@Override
	String textQuestion() {
		return JOB + CHAT.formatted("How many years of Java do you have?", "<div class='textArea' contenteditable='true'></div>");
	}

	@Override
	String choiceQuestion() {
		return JOB + CHAT.formatted("Are you willing to relocate?", CHOICES.formatted("1"));
	}

	@Test
	void otherWordsOnTheConfirmationPageAreNoConfirmation() throws Exception {
		String failed = "<title>Apply Confirmation</title><div class='applied-job-content'>Could not be applied to</div>";

		assertThat(submit(new ScriptedTab(JOB, failed))).isInstanceOf(PortalApplier.Unclear.class);
	}

	@Test
	void aJobOnTheCompanySiteIsLeftToTheUser() throws Exception {
		assertThat(applier().prepare(new ScriptedTab("<button id='company-site-button'>Apply</button>"), URL))
			.isInstanceOf(LeftToUser.class);
	}

	@Test
	void aJobWithAnUnknownButtonStopsItAndThePageIsKept() {
		ScriptedTab tab = new ScriptedTab("<script type='application/ld+json'>{}</script><button id='new-button'>Apply</button>");

		assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> applier().prepare(tab, URL))
			.withMessageContaining("Nothing was sent");
		assertThat(tab.kept).isTrue();
		assertThat(tab.actions).isEmpty();
	}

	@Test
	void whatIsNotOneClearQuestionIsNotAnswered() throws Exception {
		for (String controls : new String[] { "<input type='checkbox' id='a'><label for='a'>Java</label>", "<select></select>",
				"<input type='radio' name='a' id='b'>", CHOICES.formatted("1") + CHOICES.formatted("2"), "",
				CHOICES.formatted("1") + "<div class='textArea' contenteditable='true'></div>", "<input type='file'>" }) {
			assertThat(submit(new ScriptedTab(JOB, JOB + CHAT.formatted("Which?", controls)))).as(controls)
				.isInstanceOf(LeftToUser.class);
		}
		assertThat(asked).isEmpty();
	}

	@Test
	void choicesAreAnsweredAlthoughTheHiddenTextBoxIsThere() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB, JOB + REAL_CHAT, confirmation());

		assertThat(applier().submit(tab, URL, question -> {
			assertThat(question).isEqualTo(ScreeningQuestion.choice("What is your Notice Period?",
					List.of("Available now", "1 month", "1.5 month")));
			return new Known("1 month");
		}, events)).isEqualTo(new PortalApplier.Applied());
		assertThat(tab.actions).anyMatch(action -> action.contains("label[for=\"1 month\"]"));
		assertThat(tab.typed).isEmpty();
	}

	@Test
	void choicesOfTheLastQuestionAreNotAnsweredAgain() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB, choiceQuestion(), JOB + second("Do you have a passport?"));

		assertThat(submit(tab)).isInstanceOfSatisfying(LeftToUser.class,
				left -> assertThat(left.reason()).contains("same choices"));
		assertThat(asked).containsExactly("Are you willing to relocate?");
		assertThat(tab.kept).isTrue();
	}

	/** The application may be sent then, so it must not be tried again. */
	@Test
	void lastWordsOfTheChatAreNoQuestion() throws Exception {
		assertThat(submit(new ScriptedTab(JOB, choiceQuestion(), JOB + second("Thank you for your answers."))))
			.isInstanceOf(PortalApplier.Unclear.class);
		assertThat(asked).hasSize(1);
	}

	private static String second(String words) {
		return CHAT.formatted("Are you willing to relocate?</li><li class='botMsg'>" + words, CHOICES.formatted("1"));
	}

	@Test
	void wordsThatWereThereBeforeTheClickAreNoConfirmation() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB + "<p>If you have successfully applied to us before, wait.</p>");

		assertThat(submit(tab)).isInstanceOf(LeftToUser.class);
		assertThat(tab.actions).isEmpty();
	}

}
