package com.jobhuntagent.app.mail;

import java.net.URI;
import java.util.UUID;

import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.run.Changed;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Connects the mailbox: the user goes to Google, says yes, and comes back to the callback. */
@RestController
@RequestMapping("/api/gmail")
class GmailController {

	private static final String STATE = "gmail.state";

	private static final String CALLBACK = "/api/gmail/callback";

	private final GmailConnection connection;

	private final ApplicationEventPublisher publisher;

	GmailController(GmailConnection connection, ApplicationEventPublisher publisher) {
		this.connection = connection;
		this.publisher = publisher;
	}

	@GetMapping("/connect")
	ResponseEntity<Void> connect(HttpSession session) {
		String state = UUID.randomUUID().toString();
		session.setAttribute(STATE, state);
		return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(connection.permissionPage(redirectUri(), state))).build();
	}

	@GetMapping("/callback")
	ResponseEntity<String> callback(HttpServletRequest request, @RequestParam(required = false) String state,
			@RequestParam(required = false) String code) {
		HttpSession session = request.getSession();
		Object expected = session.getAttribute(STATE);
		// Works once. Without it, another website could connect a mailbox of its own.
		session.removeAttribute(STATE);
		if (expected == null || !expected.equals(state)) {
			return problem("This answer does not belong to a question of the app.");
		}
		if (code == null) {
			return problem("You did not allow it, so Gmail is not connected.");
		}
		try {
			connection.connect(code, redirectUri());
		}
		catch (MailException ex) {
			return problem(ex.getMessage());
		}
		publisher.publishEvent(Changed.NOW);
		return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/settings.html")).build();
	}

	@PostMapping("/disconnect")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void disconnect() {
		connection.disconnect();
		publisher.publishEvent(Changed.NOW);
	}

	private static ResponseEntity<String> problem(String message) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
			.contentType(MediaType.TEXT_PLAIN)
			.body(message + " Go back to the app and try again.");
	}

	private static String redirectUri() {
		return ServletUriComponentsBuilder.fromCurrentContextPath().path(CALLBACK).toUriString();
	}

}
