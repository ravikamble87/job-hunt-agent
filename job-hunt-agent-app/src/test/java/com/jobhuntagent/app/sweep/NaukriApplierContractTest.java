package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.time.Duration;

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
				"<input type='radio' name='a' id='b'>", CHOICES.formatted("1") + CHOICES.formatted("2"), "" }) {
			assertThat(submit(new ScriptedTab(JOB, JOB + CHAT.formatted("Which?", controls)))).as(controls)
				.isInstanceOf(LeftToUser.class);
		}
		assertThat(asked).isEmpty();
	}

	@Test
	void wordsThatWereThereBeforeTheClickAreNoConfirmation() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB + "<p>If you have successfully applied to us before, wait.</p>");

		assertThat(submit(tab)).isInstanceOf(LeftToUser.class);
		assertThat(tab.actions).isEmpty();
	}

}
