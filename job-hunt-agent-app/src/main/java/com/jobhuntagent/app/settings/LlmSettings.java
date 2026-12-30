package com.jobhuntagent.app.settings;

import java.math.BigDecimal;
import java.time.Duration;

import com.jobhuntagent.domain.LlmProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code usdToInr} converts the cost estimates of Claude, which come in dollars. */
public record LlmSettings(@NotNull @Valid Roles roles, @Valid @DefaultValue Claude claude,
		@Valid @DefaultValue Ollama ollama, @NotNull @Positive BigDecimal usdToInr) {

	public record Roles(@NotNull @Valid Model fast, @NotNull @Valid Model smart, @NotNull @Valid Model judge) {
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
					message = "must start with http:// or https://") String baseUrl) {
	}

}
