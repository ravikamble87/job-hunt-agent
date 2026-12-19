package com.jobhuntagent.app.profile;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** Content of keyword-bank.yaml: the only skills that may be claimed. */
record KeywordBank(@NotEmpty List<@NotNull @Valid Skill> skills) {

	/** {@code synonyms} are other spellings of the same skill; the list may be empty. */
	record Skill(@NotBlank String name, @NotNull List<@NotBlank String> synonyms) {
	}

}
