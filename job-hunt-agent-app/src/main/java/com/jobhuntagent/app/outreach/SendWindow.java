package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.OutreachSettings;

import org.springframework.stereotype.Component;

/** People get messages only during office hours in India. */
@Component
class SendWindow {

	private final OutreachSettings settings;

	private final Clock clock;

	SendWindow(OutreachSettings settings, Clock clock) {
		this.settings = settings;
		this.clock = clock;
	}

	boolean isOpen() {
		ZonedDateTime now = clock.instant().atZone(BusinessTime.ZONE);
		LocalTime time = now.toLocalTime();
		return settings.sendDays().contains(now.getDayOfWeek()) && !time.isBefore(settings.sendFrom())
				&& time.isBefore(settings.sendUntil());
	}

	String describe() {
		return "Messages go out from " + settings.sendFrom() + " to " + settings.sendUntil() + " on working days.";
	}

}
