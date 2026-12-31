package com.jobhuntagent.app.settings;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** The models that may be used, none of them with a paid key. */
public record LlmSettings(@Valid @DefaultValue Pinned pinned, @Valid @DefaultValue Claude claude,
		@Valid @DefaultValue Ollama ollama, @Valid @DefaultValue Gemini gemini) {

	/** Pins a task to one model. Null, the normal case, leaves the choice to the app. */
	public record Pinned(@Valid Model score, @Valid Model extract, @Valid Model research, @Valid Model draft,
			@Valid Model verify) {

		public Optional<Model> forTask(LlmTask task) {
			return Optional.ofNullable(switch (task) {
				case SCORE -> score;
				case EXTRACT -> extract;
				case RESEARCH -> research;
				case DRAFT -> draft;
				case VERIFY -> verify;
			});
		}

	}

	public record Model(@NotNull LlmProvider provider, @NotBlank String model) {

		/** As it is shown and stored, such as "ollama:qwen2.5:7b". */
		public String label() {
			return provider.name().toLowerCase() + ":" + model;
		}

	}

	/** {@code dailyCallCap} counts every attempt, per Indian calendar day. */
	public record Claude(@DefaultValue("true") boolean enabled, @DefaultValue("claude") @NotBlank String command,
			@DefaultValue("sonnet") @NotBlank String model, @DefaultValue("40") @Min(0) int dailyCallCap,
			@DefaultValue("0.5") @NotNull @Positive BigDecimal maxBudgetUsdPerCall,
			@DefaultValue("5m") @NotNull Duration timeout,
			@DefaultValue("12m") @NotNull Duration researchTimeout) {
	}

	/** The verifier checks what the primary model and Claude wrote, so it should be another model. */
	public record Ollama(
			@DefaultValue("http://localhost:11434") @Pattern(regexp = "https?://.+",
					message = "must start with http:// or https://") String url,
			@DefaultValue("qwen2.5:7b") @NotBlank String primaryModel,
			@DefaultValue("llama3.1:8b") @NotBlank String verifierModel) {

		@AssertTrue(message = "must have a verifierModel other than its primaryModel")
		public boolean isVerifierDifferent() {
			return primaryModel == null || !primaryModel.equals(verifierModel);
		}

	}

	/** The key is in secrets.yaml. */
	public record Gemini(@DefaultValue("false") boolean enabled, String apiKey,
			@DefaultValue("gemini-2.5-flash") @NotBlank String model) {

		@AssertTrue(message = "needs an apiKey in secrets.yaml when it is enabled")
		public boolean isKeyGiven() {
			return !enabled || (apiKey != null && !apiKey.isBlank());
		}

		/** Keeps the key out of logs. */
		@Override
		public String toString() {
			return "Gemini[model=" + model + ", enabled=" + enabled + "]";
		}

	}

}
