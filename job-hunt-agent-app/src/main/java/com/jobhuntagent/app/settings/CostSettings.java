package com.jobhuntagent.app.settings;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code usdToInr} converts the cost estimates of Claude, which come in dollars. */
public record CostSettings(@DefaultValue("1000") @NotNull @PositiveOrZero BigDecimal monthlyLimitInr,
		@DefaultValue("true") boolean paidServicesNeedApproval,
		@DefaultValue("85") @NotNull @Positive BigDecimal usdToInr) {
}
