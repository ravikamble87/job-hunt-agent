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

/** {@code usdToInr} converts the cost estimates of Claude, which come in dollars. */
public record LlmSettings(@Valid @DefaultValue Models models, @Valid @DefaultValue Claude claude,
		@Valid @DefaultValue Ollama ollama, @Valid @DefaultValue Gemini gemini, @NotNull @Positive BigDecimal usdToInr) {

	/** Pins a task to one model. Null, the normal case, leaves the choice to the app. */
	public record Models(@Valid Model score, @Valid Model extract, @Valid Model research, @Valid Model draft,
			@Valid Model judge) {

		public Optional<Model> pinned(LlmTask task) {
			return Optional.ofNullable(switch (task) {
				case SCORE -> score;
				case EXTRACT -> extract;
				case RESEARCH -> research;
				case DRAFT -> draft;
				case JUDGE -> judge;
			});
		}

	}

	public record Model(@NotNull LlmProvider provider, @NotBlank String model) {
	}

	/** {@code dailyCallCap} counts every attempt, per Indian calendar day. */
	public record Claude(@DefaultValue("claude") @NotBlank String command,
			@DefaultValue("40") @Min(0) int dailyCallCap,
			@DefaultValue("0.50") @NotNull @Positive BigDecimal maxBudgetUsdPerCall,
			@DefaultValue("5m") @NotNull Duration timeout) {
	}

	public record Ollama(
			@DefaultValue("http://localhost:11434") @Pattern(regexp = "https?://.+",
					message = "must start with http:// or https://") String baseUrl,
			@DefaultValue("qwen2.5:7b") @NotBlank String model) {
	}

	/** Without a key Gemini is not used. */
	public record Gemini(String apiKey, String model) {

		@AssertTrue(message = "needs a model when api-key is set")
		public boolean isModelNamed() {
			return !enabled() || (model != null && !model.isBlank());
		}

		public boolean enabled() {
			return apiKey != null && !apiKey.isBlank();
		}

		/** Keeps the key out of logs. */
		@Override
		public String toString() {
			return "Gemini[model=" + model + ", enabled=" + enabled() + "]";
		}

	}

}
