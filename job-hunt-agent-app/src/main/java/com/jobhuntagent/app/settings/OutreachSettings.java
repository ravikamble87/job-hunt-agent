package com.jobhuntagent.app.settings;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** Times and days are in India. */
public record OutreachSettings(
		@DefaultValue("Senior Java backend engineer, 15+ years in Java, Spring Boot, microservices and cloud architecture")
		@NotBlank String background, @DefaultValue("5") @Min(0) int maxEmailsPerDay,
		@DefaultValue("21") @Min(1) int closeAfterNoReplyDays, @DefaultValue("09:30") @NotNull LocalTime sendFrom,
		@DefaultValue("18:00") @NotNull LocalTime sendUntil,
		@DefaultValue({ "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY" }) @NotNull List<DayOfWeek> sendDays,
		@DefaultValue("true") boolean sendAutomatically) {

	@AssertTrue(message = "must have a sendFrom before its sendUntil")
	public boolean isWindowValid() {
		return sendFrom == null || sendUntil == null || sendFrom.isBefore(sendUntil);
	}

}
