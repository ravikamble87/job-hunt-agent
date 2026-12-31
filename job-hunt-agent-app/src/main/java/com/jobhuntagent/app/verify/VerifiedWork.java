package com.jobhuntagent.app.verify;

import java.util.List;
import java.util.function.UnaryOperator;

import com.jobhuntagent.app.llm.Caller;
import com.jobhuntagent.app.llm.LlmClient;
import com.jobhuntagent.app.llm.LlmException;
import com.jobhuntagent.app.llm.LlmRequest;
import com.jobhuntagent.app.llm.ModelAnswer;

import org.springframework.stereotype.Component;

/** Asks a model, has the answer verified, and lets it be done again once if it was rejected. */
@Component
public class VerifiedWork {

	/** {@code verification} is the last one; if it failed, the user has to look. */
	public record Work(String text, Verification verification) {
	}

	private final LlmClient llm;

	private final OutputVerifier verifier;

	VerifiedWork(LlmClient llm, OutputVerifier verifier) {
		this.llm = llm;
		this.verifier = verifier;
	}

	/**
	 * @param clean what is done to each answer before it is checked, such as removing quotes
	 * @param question for the other model; null if the rules are enough
	 */
	public Work ask(Caller caller, LlmRequest request, UnaryOperator<String> clean, List<Rule> rules, String question)
			throws LlmException, InterruptedException {
		Work first = attempt(caller, request, clean, rules, question);
		if (!first.verification().failed()) {
			return first;
		}
		caller.events().say("I do it once more, better this time.");
		LlmRequest again = request.withPrompt(request.prompt() + "\nYour last answer was:\n-----\n" + first.text()
				+ "\n-----\nIt was rejected: " + first.verification().warning() + "\nAnswer again without these mistakes.\n");
		try {
			return attempt(caller, again, clean, rules, question);
		}
		catch (LlmException ex) {
			// The first answer with its warning is better than nothing.
			return first;
		}
	}

	private Work attempt(Caller caller, LlmRequest request, UnaryOperator<String> clean, List<Rule> rules,
			String question) throws LlmException, InterruptedException {
		ModelAnswer answer = llm.ask(caller, request);
		String text = clean.apply(answer.text());
		return new Work(text, verifier.verify(new Output(caller.agent(), caller.subject(), request.task(), answer.model(),
				text, rules, question), caller.events()));
	}

}
