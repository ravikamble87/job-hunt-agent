package com.jobhuntagent.app.outreach;

import java.util.List;
import java.util.Set;

import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.outreach.ActionView.HistoryEntry;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.ReplyKind;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For the page with contacts and actions. This is the only way to approve something. */
@RestController
@RequestMapping("/api")
class ActionController {

	record Board(List<ActionView> actions, boolean gmailConnected, String sendTimes, int invitesLeft, int messagesLeft,
			int mailsLeft) {
	}

	record Text(String subject, @NotNull String text) {
	}

	record Approved(int approved) {
	}

	private final ActionBoard board;

	private final Contacts contacts;

	private final Dispatcher dispatcher;

	private final Outbox outbox;

	private final MailSender mail;

	private final SendWindow window;

	ActionController(ActionBoard board, Contacts contacts, Dispatcher dispatcher, Outbox outbox, MailSender mail,
			SendWindow window) {
		this.board = board;
		this.contacts = contacts;
		this.dispatcher = dispatcher;
		this.outbox = outbox;
		this.mail = mail;
		this.window = window;
	}

	@GetMapping("/actions")
	Board actions(@RequestParam(defaultValue = "false") boolean archived) {
		return new Board(board.find(archived), mail.connected(), window.describe(), outbox.leftToday(ActionType.LINKEDIN_INVITE),
				outbox.leftToday(ActionType.LINKEDIN_MESSAGE), outbox.leftToday(ActionType.EMAIL));
	}

	@GetMapping("/actions/{id}/history")
	List<HistoryEntry> history(@PathVariable long id) {
		return board.history(id);
	}

	@PostMapping("/actions/{id}/approve")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void approve(@PathVariable long id) {
		check(board.approve(Set.of(id)) == 1);
		dispatcher.approved();
	}

	/**
	 * The page sends the ids it shows, so nothing is approved that was added in the meantime and
	 * that the user has never seen.
	 */
	@PostMapping("/actions/approve-all")
	Approved approveAll(@RequestBody @Size(max = 1000) Set<Long> ids) {
		int approved = board.approve(ids);
		dispatcher.approved();
		return new Approved(approved);
	}

	@PostMapping("/actions/{id}/reject")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reject(@PathVariable long id) {
		check(board.reject(id) == 1);
	}

	@PostMapping("/actions/{id}/undo")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void undo(@PathVariable long id) {
		check(board.undo(id) == 1);
	}

	@PostMapping("/actions/{id}/close")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void close(@PathVariable long id) {
		check(board.close(id) == 1);
	}

	@PutMapping("/actions/{id}/text")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void edit(@PathVariable long id, @RequestBody Text text) {
		check(board.edit(id, text.subject(), text.text()));
	}

	@PostMapping("/actions/{id}/reply")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void replied(@PathVariable long id, @RequestParam ReplyKind kind) {
		check(board.replied(id, kind, null));
	}

	@PostMapping("/actions/send")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void send() {
		dispatcher.sendNow();
	}

	@GetMapping("/contacts")
	List<Contacts.Entry> contacts() {
		return contacts.findAll();
	}

	@PostMapping("/contacts/{id}/do-not-contact")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void doNotContact(@PathVariable long id) {
		board.silence(id);
	}

	/** Its state has changed since the page was drawn, or it never existed. */
	private static void check(boolean done) {
		if (!done) {
			throw new ResponseStatusException(HttpStatus.CONFLICT);
		}
	}

	@ExceptionHandler
	ProblemDetail handle(IllegalArgumentException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

}
