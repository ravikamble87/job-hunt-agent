package com.jobhuntagent.app.verify;

import java.time.Clock;
import java.util.List;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.llm.Caller;
import com.jobhuntagent.app.llm.LlmClient;
import com.jobhuntagent.app.llm.LlmException;
import com.jobhuntagent.app.llm.LlmRequest;
import com.jobhuntagent.app.llm.ModelAnswer;
import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import com.jobhuntagent.domain.Verdict;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Not @Transactional, which would not count for the tests inherited from the contract.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RulesThenModelVerifierTest extends OutputVerifierContractTest {

	private static final Model OTHER = new Model(LlmProvider.OLLAMA, "llama");

	private final LlmClient llm = mock();

	private final JdbcClient jdbcClient;

	private final OutputVerifier verifier;

	@Autowired
	RulesThenModelVerifierTest(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
		this.verifier = new RulesThenModelVerifier(llm, jdbcClient, JsonMapper.shared(), Clock.systemUTC());
	}

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("DELETE FROM verification").update();
	}

	@Override
	OutputVerifier verifier() {
		return verifier;
	}

	@Override
	void otherModelSays(String reply) throws Exception {
		if (reply == null) {
			when(llm.askAnother(any(), any(), eq(AUTHOR))).thenThrow(new LlmException(LlmOutcome.FAILED, "None."));
		}
		else {
			when(llm.askAnother(any(), any(), eq(AUTHOR))).thenReturn(new ModelAnswer(reply, OTHER));
		}
	}

	@Override
	List<String> storedVerdicts() {
		return jdbcClient.sql("SELECT verdict FROM verification ORDER BY id").query(String.class).list();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Looks good!", "[]", "{\"acceptable\": \"yes\"}", "{\"problems\": [], \"acceptable\": false}" })
	void anUselessOpinionDoesNotCount(String reply) throws Exception {
		otherModelSays(reply);

		assertThat(verifier.verify(new Output(AgentType.EMAIL_DRAFTER, "job:1", LlmTask.DRAFT, AUTHOR, "Hi", List.of(),
				"It wrote a greeting."), EVENTS).verdict()).isEqualTo(Verdict.RULES_ONLY);
	}

	/** A verdict about the beginning must not look like one about everything. */
	@Test
	void theOtherModelSeesAllOfItOrNothing() throws Exception {
		otherModelSays("{\"problems\": [], \"acceptable\": true}");
		String longest = "x".repeat(RulesThenModelVerifier.MOST_TEXT - 3) + "end";

		assertThat(verifier.verify(output(longest), EVENTS).verdict()).isEqualTo(Verdict.PASSED);
		assertThat(verifier.verify(output(longest + "!"), EVENTS).verdict()).isEqualTo(Verdict.RULES_ONLY);

		ArgumentCaptor<LlmRequest> request = ArgumentCaptor.captor();
		verify(llm, times(1)).askAnother(any(), request.capture(), eq(AUTHOR));
		assertThat(request.getValue().prompt()).contains(longest);
	}

	private static Output output(String text) {
		return new Output(AgentType.COMPANY_RESEARCH, "research:1", LlmTask.RESEARCH, AUTHOR, text, List.of(), "It searched the web.");
	}

	@Test
	void rejectedWorkIsDoneAgainOnce() throws Exception {
		when(llm.ask(any(), any())).thenReturn(new ModelAnswer("too long to be allowed", AUTHOR),
				new ModelAnswer("short", AUTHOR));

		VerifiedWork.Work work = ask();

		assertThat(work.text()).isEqualTo("short");
		assertThat(work.verification().failed()).isFalse();
		ArgumentCaptor<LlmRequest> requests = ArgumentCaptor.captor();
		verify(llm, times(2)).ask(any(), requests.capture());
		assertThat(requests.getValue().prompt()).startsWith("Write").contains("too long to be allowed", "at most 10 are allowed");
		assertThat(storedVerdicts()).containsExactly("FAILED", "RULES_ONLY");
	}

	@Test
	void workThatFailsTwiceIsForTheUser() throws Exception {
		when(llm.ask(any(), any())).thenReturn(new ModelAnswer("always far too long", AUTHOR));

		VerifiedWork.Work work = ask();

		assertThat(work.verification().warning()).contains("at most 10 are allowed");
		verify(llm, times(2)).ask(any(), any());
	}

	private VerifiedWork.Work ask() throws Exception {
		return new VerifiedWork(llm, verifier).ask(new Caller(AgentType.EMAIL_DRAFTER, "job:1", EVENTS),
				LlmRequest.text(LlmTask.DRAFT, "Write"), String::strip, List.of(Rule.atMost(10)), null);
	}

}
