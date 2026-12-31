package com.jobhuntagent.app.dashboard;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * The settings as the app uses them. The defaults are not repeated here: they are what the same
 * records contain when nothing is configured.
 */
class EffectiveSettings {

	/** {@code section} is the first word of the name, such as "apply" or "portal naukri". */
	record Setting(String section, String name, String value, boolean isDefault) {
	}

	/** Never shown, not even in part. Whole sections, so that a new secret in them is safe too. */
	private static final Set<String> SECRET_SECTIONS = Set.of("login", "database");

	private static final String SECRET_NAME = "(?i).*(key|secret|password|token)";

	private EffectiveSettings() {
	}

	static List<Setting> of(JobHuntSettings settings) {
		JobHuntSettings defaults = bind(JobHuntSettings.class, Map.of());
		List<Setting> all = new ArrayList<>();
		for (RecordComponent part : JobHuntSettings.class.getRecordComponents()) {
			String name = part.getName();
			if (SECRET_SECTIONS.contains(name) || name.equals("portals")) {
				continue;
			}
			add(all, part.getType().isRecord() ? name : "general", part.getType().isRecord() ? "" : name, value(part, settings),
					value(part, defaults));
		}
		for (PortalSettings portal : settings.portals()) {
			add(all, "portal " + portal.name(), "", portal,
					bind(PortalSettings.class, Map.of("name", portal.name(), "url", portal.url())));
		}
		return all;
	}

	private static <T> T bind(Class<T> type, Map<String, String> values) {
		return new Binder(new MapConfigurationPropertySource(values)).bindOrCreate("", type);
	}

	private static void add(List<Setting> all, String section, String name, Object value, Object standard) {
		if (value != null && value.getClass().isRecord()) {
			for (RecordComponent part : value.getClass().getRecordComponents()) {
				add(all, section, name.isEmpty() ? part.getName() : name + "." + part.getName(), value(part, value),
						(standard != null) ? value(part, standard) : null);
			}
			return;
		}
		boolean isDefault = Objects.equals(value, standard);
		String text = name.matches(SECRET_NAME) ? (value != null) ? "set" : "not set" : text(value);
		all.add(new Setting(section, name, text, isDefault));
	}

	private static String text(Object value) {
		if (value == null) {
			return "not set";
		}
		return (value instanceof List<?> list) ? String.join("; ", list.stream().map(String::valueOf).toList())
				: value.toString();
	}

	private static Object value(RecordComponent part, Object owner) {
		try {
			part.getAccessor().setAccessible(true);
			return part.getAccessor().invoke(owner);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
