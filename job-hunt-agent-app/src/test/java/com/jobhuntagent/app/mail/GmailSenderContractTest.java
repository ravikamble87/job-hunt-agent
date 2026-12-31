package com.jobhuntagent.app.mail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Base64;
import java.util.regex.Pattern;

import com.jobhuntagent.app.mail.MailSender.MailException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class GmailSenderContractTest extends MailSenderContractTest {

	private static final String CALLBACK = "http://localhost:8080/api/gmail/callback";

	@TempDir
	private Path folder;

	private FakeGoogle google;

	private GmailConnection connection;

	@BeforeEach
	void start() throws IOException {
		google = new FakeGoogle();
		connection = connection();
	}

	@AfterEach
	void stop() {
		google.close();
	}

	@Override
	MailSender sender() {
		google.permission = true;
		try {
			connection.connect("code", CALLBACK);
		}
		catch (MailException ex) {
			throw new AssertionError(ex);
		}
		// Another one, as after a restart: it has only the file.
		return new GmailSender(connection(), MailConfig.client(google.url()), JsonMapper.shared());
	}

	@Override
	MailSender sender(Trouble trouble) {
		MailSender sender = sender();
		google.permission = trouble != Trouble.NO_PERMISSION;
		google.sendStatus = switch (trouble) {
			case NO_PERMISSION -> 200;
			case BAD_MAIL -> 400;
			case LOST_ANSWER -> 0;
		};
		return sender;
	}

	@Override
	String received() {
		String mail = new String(Base64.getUrlDecoder()
			.decode(JsonMapper.shared().readTree(google.sent).path("raw").asString()), StandardCharsets.UTF_8);
		int body = mail.indexOf("\r\n\r\n");
		String head = Pattern.compile("=\\?UTF-8\\?B\\?([^?]+)\\?=(\\r\\n )?")
			.matcher(mail.substring(0, body))
			.replaceAll(word -> new String(Base64.getDecoder().decode(word.group(1)), StandardCharsets.UTF_8));
		return head + "\n\n" + new String(Base64.getMimeDecoder().decode(mail.substring(body)), StandardCharsets.UTF_8);
	}

	@Override
	void answer(String from, String text, boolean automatic) {
		google.messages.add("""
				{"labelIds": ["INBOX"], "snippet": "%s", "payload": {"headers": [{"name": "From", "value": "%s"}%s]}}"""
			.formatted(text, from, automatic ? ", {\"name\": \"Auto-Submitted\", \"value\": \"auto-replied\"}" : ""));
	}

	@Test
	void aPermissionThatWasTakenBackIsForgotten() {
		MailSender sender = sender(Trouble.NO_PERMISSION);
		assertThat(sender.connected()).isTrue();

		assertThatExceptionOfType(MailException.class).isThrownBy(() -> sender.send("kim@example.com", "Hi", "Hello"));

		assertThat(sender.connected()).isFalse();
		assertThat(google.sent).isNull();
	}

	@Test
	void onlyTheMailboxOfTheSettingsIsConnected() {
		google.mailbox = "other@example.com";

		assertThatExceptionOfType(MailException.class).isThrownBy(() -> connection.connect("code", CALLBACK))
			.withMessageContaining("another mailbox");
		assertThat(connection.connected()).isFalse();
	}

	@Test
	void bothPermissionsAreNeeded() {
		google.scope = GmailConnection.SCOPES.getFirst();

		assertThatExceptionOfType(MailException.class).isThrownBy(() -> connection.connect("code", CALLBACK))
			.withMessageContaining("both");
	}

	@Test
	void googleIsAskedForALastingPermission() {
		assertThat(connection.permissionPage(CALLBACK, "state-1")).startsWith("https://accounts.google.com/")
			.contains("access_type=offline", "state=state-1", "gmail.send", "gmail.readonly", "callback")
			.doesNotContain("client-secret");
	}

	@Test
	void disconnectingDeletesTheToken() throws Exception {
		connection.connect("code", CALLBACK);
		assertThat(Files.readString(folder.resolve("gmail-token.json"))).contains("refresh");

		connection.disconnect();

		assertThat(folder).isEmptyDirectory();
	}

	private GmailConnection connection() {
		return new GmailConnection(folder.resolve("gmail-token.json"), "me@example.com", FakeGoogle.CLIENT,
				MailConfig.client(google.url()), MailConfig.client(google.url()), JsonMapper.shared(), Clock.systemUTC());
	}

}
