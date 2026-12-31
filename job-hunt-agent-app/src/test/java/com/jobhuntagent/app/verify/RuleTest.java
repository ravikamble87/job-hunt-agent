package com.jobhuntagent.app.verify;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class RuleTest {

	@Test
	void lengthCountsEveryCharacter() {
		assertThat(Rule.atMost(5).problem("12345")).isEmpty();
		assertThat(Rule.atMost(5).problem("123456")).contains("The text has 6 characters; at most 5 are allowed.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "Hi [Name],", "Hi {name}", "I like <Company>", "Call XXX" })
	void placeholdersAreFound(String text) {
		assertThat(Rule.noPlaceholders().problem(text)).isPresent();
	}

	@Test
	void ordinaryTextHasNoPlaceholders() {
		assertThat(Rule.noPlaceholders().problem("Java (17+), 5 < 6, at Acme.")).isEmpty();
	}

	@Test
	void forbiddenClaimsAreFoundInAnyForm() {
		Rule rule = Rule.neverClaims(List.of("own business", "AWS certified"));

		assertThat(rule.problem("I run my OWN-business.")).isPresent();
		assertThat(rule.problem("I am aws\ncertified")).isPresent();
		assertThat(rule.problem("My own businesslike way; not certified.")).isEmpty();
	}

	@Test
	void inventedNumbersAreFound() {
		Rule rule = Rule.onlyNumbersFrom("15+ years, 900 ms", null, "Java 21");

		assertThat(rule.problem("With 15 years of Java 21")).isEmpty();
		assertThat(rule.problem("I led 40 people for 15 years")).contains("These numbers are not in the facts: 40.");
	}

}
