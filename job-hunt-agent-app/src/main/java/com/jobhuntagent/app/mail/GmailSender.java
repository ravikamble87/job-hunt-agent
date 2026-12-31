package com.jobhuntagent.app.mail;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jobhuntagent.app.mail.MailSender.MailException.Kind;
import org.jsoup.parser.Parser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.HtmlUtils;

/**
 * Gmail through its web API. Mails are HTML only because the signature is: Gmail adds it by
 * itself only to what is written on its own pages.
 */
class GmailSender implements MailSender {

	private static final Pattern ADDRESS = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

	private final GmailConnection connection;

	private final RestClient api;

	private final JsonMapper jsonMapper;

	GmailSender(GmailConnection connection, RestClient api, JsonMapper jsonMapper) {
		this.connection = connection;
		this.api = api;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public boolean connected() {
		return connection.connected();
	}

	@Override
	public String send(String to, String subject, String text) throws MailException, InterruptedException {
		// Also keeps line breaks out, which could add recipients.
		if (to == null || !ADDRESS.matcher(to).matches()) {
			throw new MailException(Kind.REFUSED, "The address does not look right.");
		}
		String mail = mail(to, subject, text, signature());
		Map<String, String> body = Map.of("raw", Base64.getUrlEncoder().encodeToString(mail.getBytes(StandardCharsets.UTF_8)));
		String token = connection.accessToken();
		try {
			String conversation = jsonMapper.readTree(api.post()
				.uri("/gmail/v1/users/me/messages/send")
				.header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.body(jsonMapper.writeValueAsString(body))
				.retrieve()
				.body(String.class)).path("threadId").asString("");
			if (conversation.isEmpty()) {
				throw new MailException(Kind.UNCLEAR, "Gmail did not confirm the mail.");
			}
			return conversation;
		}
		catch (RestClientResponseException ex) {
			int status = ex.getStatusCode().value();
			if (status == 400) {
				throw new MailException(Kind.REFUSED, "Gmail did not accept the mail.");
			}
			throw (status < 500) ? new MailException(Kind.NOT_NOW, "Gmail does not send right now (error " + status + ").")
					: new MailException(Kind.UNCLEAR, "Gmail had a problem while it was sending.");
		}
		// The answer got lost, or could not be read; the mail may be on its way.
		catch (RuntimeException ex) {
			throw new MailException(Kind.UNCLEAR, "The connection to Gmail broke off.");
		}
	}

	@Override
	public Optional<Reply> findReply(String conversationId) throws MailException, InterruptedException {
		JsonNode conversation = get("/gmail/v1/users/me/threads/" + conversationId
				+ "?format=metadata&metadataHeaders=From&metadataHeaders=Auto-Submitted");
		for (JsonNode message : conversation.path("messages")) {
			if (message.path("labelIds").valueStream().anyMatch(label -> label.asString("").equals("SENT"))) {
				continue;
			}
			String text = Parser.unescapeEntities(message.path("snippet").asString(""), false);
			if (header(message, "From").matches("(?i).*(mailer-daemon|postmaster)@.*")) {
				return Optional.of(new Reply(text, true));
			}
			String automatic = header(message, "Auto-Submitted");
			if (automatic.isEmpty() || automatic.equalsIgnoreCase("no")) {
				return Optional.of(new Reply(text, false));
			}
		}
		return Optional.empty();
	}

	/** Of the main address; empty if there is none. */
	private String signature() throws MailException, InterruptedException {
		for (JsonNode address : get("/gmail/v1/users/me/settings/sendAs").path("sendAs")) {
			if (address.path("isPrimary").asBoolean(false)) {
				return address.path("signature").asString("");
			}
		}
		return "";
	}

	private JsonNode get(String path) throws MailException, InterruptedException {
		String token = connection.accessToken();
		try {
			return jsonMapper.readTree(
					api.get().uri(path).header("Authorization", "Bearer " + token).retrieve().body(String.class));
		}
		catch (RestClientException ex) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			throw new MailException(Kind.NOT_NOW, "Gmail does not answer right now.");
		}
	}

	private static String header(JsonNode message, String name) {
		return message.path("payload")
			.path("headers")
			.valueStream()
			.filter(header -> header.path("name").asString("").equalsIgnoreCase(name))
			.map(header -> header.path("value").asString("").strip())
			.findFirst()
			.orElse("");
	}

	/** Gmail fills in the sender and the date. */
	static String mail(String to, String subject, String text, String signature) {
		String html = "<div>" + HtmlUtils.htmlEscape(text.strip(), "UTF-8").replaceAll("\\R", "<br>") + "</div>"
				+ (signature.isBlank() ? "" : "<br><div>" + signature + "</div>");
		return "To: " + to + "\r\nSubject: " + encoded((subject != null) ? subject : "") + "\r\nMIME-Version: 1.0\r\n"
				+ "Content-Type: text/html; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
				+ Base64.getMimeEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
	}

	/** A line of a header may have 75 characters, so longer subjects become several words. */
	private static String encoded(String subject) {
		StringBuilder words = new StringBuilder();
		StringBuilder part = new StringBuilder();
		for (int character : subject.replaceAll("\\s+", " ").strip().codePoints().toArray()) {
			part.appendCodePoint(character);
			if (part.toString().getBytes(StandardCharsets.UTF_8).length > 40) {
				words.append(word(part)).append("\r\n ");
				part.setLength(0);
			}
		}
		return words.append(word(part)).toString();
	}

	private static String word(StringBuilder part) {
		return "=?UTF-8?B?" + Base64.getEncoder().encodeToString(part.toString().getBytes(StandardCharsets.UTF_8)) + "?=";
	}

}
