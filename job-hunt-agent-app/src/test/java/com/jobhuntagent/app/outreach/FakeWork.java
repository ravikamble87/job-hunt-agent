package com.jobhuntagent.app.outreach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import com.jobhuntagent.app.llm.LlmException;
import com.jobhuntagent.app.llm.LlmRequest;
import com.jobhuntagent.app.verify.Rule;
import com.jobhuntagent.app.verify.Verification;
import com.jobhuntagent.app.verify.VerifiedWork;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.Verdict;
import org.mockito.Mockito;

import static org.mockito.ArgumentMatchers.any;

/** Models that answer what a test says, one after the other. The rules are the real ones. */
public final class FakeWork {

	public final List<LlmRequest> requests = new ArrayList<>();

	public final VerifiedWork work = Mockito.mock(VerifiedWork.class);

	/** Null stands for a model that cannot be reached. The last answer is repeated. */
	public FakeWork(String... answers) {
		List<String> left = new ArrayList<>(Arrays.asList(answers));
		try {
			Mockito.when(work.ask(any(), any(), any(), any(), any())).thenAnswer(call -> {
				requests.add(call.getArgument(1));
				String answer = (left.size() > 1) ? left.removeFirst() : left.getFirst();
				if (answer == null) {
					throw new LlmException(LlmOutcome.FAILED, "No model is there.");
				}
				String text = call.<UnaryOperator<String>>getArgument(2).apply(answer);
				List<String> problems = call.<List<Rule>>getArgument(3)
					.stream()
					.map(rule -> rule.problem(text))
					.flatMap(Optional::stream)
					.toList();
				return new VerifiedWork.Work(text, new Verification(problems.isEmpty() ? Verdict.PASSED : Verdict.FAILED, problems));
			});
		}
		catch (LlmException | InterruptedException ex) {
			throw new AssertionError(ex);
		}
	}

}
