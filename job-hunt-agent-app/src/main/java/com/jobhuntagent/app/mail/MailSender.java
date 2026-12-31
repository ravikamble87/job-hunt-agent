package com.jobhuntagent.app.mail;

import java.util.Optional;

/** The mailbox of the user. It sends one mail at a time and sees only the conversations it started. */
public interface MailSender {

	/** {@code undelivered}: the mail came back, so nobody has read it. */
	record Reply(String text, boolean undelivered) {
	}

	/** False until the user has allowed it. */
	boolean connected();

	/** Returns the id of the conversation. The signature of the mailbox is added. */
	String send(String to, String subject, String text) throws MailException, InterruptedException;

	/** What the other side wrote; automatic answers do not count. */
	Optional<Reply> findReply(String conversationId) throws MailException, InterruptedException;

	/** The message is a sentence for the user. */
	class MailException extends Exception {

		public enum Kind {

			/** Nothing was sent, and nothing will be before the user or the time has changed something. */
			NOT_NOW,
			/** This mail cannot be sent. */
			REFUSED,
			/** It may have been sent. */
			UNCLEAR

		}

		private final Kind kind;

		public MailException(Kind kind, String message) {
			super(message);
			this.kind = kind;
		}

		public Kind kind() {
			return kind;
		}

	}

}
