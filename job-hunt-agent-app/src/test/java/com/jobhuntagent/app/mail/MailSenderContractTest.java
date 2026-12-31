package com.jobhuntagent.app.mail;

import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.mail.MailSender.MailException.Kind;
import com.jobhuntagent.app.mail.MailSender.Reply;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link MailSender} has to do. */
abstract class MailSenderContractTest {

	enum Trouble {

		/** The mailbox is not connected, or the user took the permission back. */
		NO_PERMISSION,
		/** The mail is not accepted. */
		BAD_MAIL,
		/** The connection breaks while the mail is on its way. */
		LOST_ANSWER

	}

	/** A mailbox that works. */
	abstract MailSender sender();

	abstract MailSender sender(Trouble trouble);

	/** The mail that arrived last, decoded. */
	abstract String received();

	/** Puts an answer into the conversation. */
	abstract void answer(String from, String text, boolean automatic);

	@Test
	void sendsAMailWithTheSignatureOfTheMailbox() throws Exception {
		String conversation = sender().send("kim@example.com", "Grüße: Java Lead", "Hi Kim,\n<b>is it open?</b>");

		assertThat(conversation).isNotBlank();
		assertThat(received()).contains("To: kim@example.com", "Subject: Grüße: Java Lead", "Hi Kim,<br>&lt;b&gt;is it open?&lt;/b&gt;",
				"<i>My signature</i>");
	}

	/** A line break in an address or a subject could add more recipients. */
	@Test
	void nobodyElseGetsIt() throws Exception {
		sender().send("kim@example.com", "Hi\r\nBcc: other@example.com", "Hello");
		assertThat(received()).contains("Subject: Hi Bcc: other@example.com").doesNotContain("\nBcc:");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "kim", "kim@example.com, lee@example.com", "kim@example.com\r\nBcc: lee@example.com" })
	void onlyARealAddressIsAccepted(String address) {
		assertThatExceptionOfType(MailException.class).isThrownBy(() -> sender().send(address, "Hi", "Hello"))
			.returns(Kind.REFUSED, MailException::kind);
	}

	@Test
	void saysWhetherTheMailMayHaveGoneOut() {
		assertThat(kind(Trouble.NO_PERMISSION)).isEqualTo(Kind.NOT_NOW);
		assertThat(kind(Trouble.BAD_MAIL)).isEqualTo(Kind.REFUSED);
		assertThat(kind(Trouble.LOST_ANSWER)).isEqualTo(Kind.UNCLEAR);
	}

	@Test
	void findsTheAnswer() throws Exception {
		MailSender sender = sender();
		String conversation = sender.send("kim@example.com", "Hi", "Hello");
		assertThat(sender.findReply(conversation)).isEmpty();

		answer("Kim <kim@example.com>", "Out of office", true);
		assertThat(sender.findReply(conversation)).isEmpty();
		answer("Kim <kim@example.com>", "Let&#39;s talk", false);
		assertThat(sender.findReply(conversation)).contains(new Reply("Let's talk", false));
	}

	@Test
	void noticesThatAMailCameBack() throws Exception {
		MailSender sender = sender();
		String conversation = sender.send("kim@example.com", "Hi", "Hello");
		answer("Mail Delivery Subsystem <mailer-daemon@example.com>", "Address not found", true);

		assertThat(sender.findReply(conversation)).contains(new Reply("Address not found", true));
	}

	private Kind kind(Trouble trouble) {
		try {
			sender(trouble).send("kim@example.com", "Hi", "Hello");
			throw new AssertionError("It was sent");
		}
		catch (MailException ex) {
			return ex.kind();
		}
		catch (InterruptedException ex) {
			throw new AssertionError(ex);
		}
	}

}
