package com.jobhuntagent.app.settings;

import java.util.List;

import com.jobhuntagent.domain.WorkMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** What the user looks for. */
public record RelevanceSettings(
		@DefaultValue({ "Java", "Spring Boot", "Microservices", "AWS", "Cloud", "Distributed systems" })
		@NotEmpty List<@NotBlank String> stack,
		@DefaultValue({ "Remote India", "Remote Global", "Pune", "Bengaluru", "Hyderabad" })
		@NotEmpty List<@NotBlank String> locations,
		@DefaultValue({ "REMOTE", "HYBRID", "ONSITE" }) @NotEmpty List<@NotNull WorkMode> workModes) {
}
