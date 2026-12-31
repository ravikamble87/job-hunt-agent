package com.jobhuntagent.app.dashboard;

import java.util.List;

import com.jobhuntagent.app.dashboard.EffectiveSettings.Setting;
import com.jobhuntagent.app.llm.LlmClient;
import com.jobhuntagent.app.llm.ModelScorecard;
import com.jobhuntagent.app.llm.PaidServices;
import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.settings.JobHuntSettings;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Shows the settings; they are changed in the files. Only the permission for a paid service is given here. */
@RestController
@RequestMapping("/api/settings")
class SettingsController {

	record PaidService(String name, boolean allowed) {
	}

	record View(List<Setting> settings, List<ModelScorecard.Row> scorecard, List<PaidService> paidServices,
			boolean gmailConnected) {
	}

	private final JobHuntSettings settings;

	private final ModelScorecard scorecard;

	private final PaidServices paidServices;

	private final LlmClient models;

	private final MailSender mail;

	SettingsController(JobHuntSettings settings, ModelScorecard scorecard, PaidServices paidServices, LlmClient models,
			MailSender mail) {
		this.settings = settings;
		this.scorecard = scorecard;
		this.paidServices = paidServices;
		this.models = models;
		this.mail = mail;
	}

	@GetMapping
	View settings() {
		return new View(EffectiveSettings.of(settings), scorecard.findAll(),
				models.paidServices().stream().map(name -> new PaidService(name, paidServices.allowed(name))).toList(),
				mail.connected());
	}

	@PutMapping("/paid-services/{name}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void allow(@PathVariable String name) {
		check(name);
		paidServices.allow(name);
	}

	@DeleteMapping("/paid-services/{name}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void forbid(@PathVariable String name) {
		check(name);
		paidServices.forbid(name);
	}

	private void check(String name) {
		if (!models.paidServices().contains(name)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
	}

}
