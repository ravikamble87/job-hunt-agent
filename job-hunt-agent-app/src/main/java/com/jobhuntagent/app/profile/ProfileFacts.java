package com.jobhuntagent.app.profile;

import java.time.YearMonth;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** Content of profile-facts.yaml: the only facts about the candidate that may be used. */
record ProfileFacts(@NotBlank String name, @NotEmpty List<@NotBlank String> approvedTitles,
		@NotEmpty List<@NotNull @Valid Employer> employers, @NotEmpty List<@NotNull @Valid ProofPoint> proofPoints) {

	/** {@code id} is a short key that proof points refer to. */
	record Employer(@NotBlank String id, @NotBlank String name,
			@NotEmpty List<@NotNull @Valid Position> positions) {
	}

	/** {@code end} is null for the current position. */
	record Position(@NotBlank String title, @NotNull YearMonth start, YearMonth end) {
	}

	/** A verifiable achievement. {@code skills} are names from the keyword bank. */
	record ProofPoint(@NotBlank String id, @NotBlank String employer, @NotBlank String statement,
			@NotNull List<@NotBlank String> skills) {
	}

}
