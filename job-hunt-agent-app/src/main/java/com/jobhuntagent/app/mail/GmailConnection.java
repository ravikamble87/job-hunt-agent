package com.jobhuntagent.app.mail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.mail.MailSender.MailException.Kind;
import com.jobhuntagent.app.settings.LoginSettings;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * The permission of the user to use their mailbox. Separate from the login, which asks for no
 * data at all. The token is a file in the private folder; without it nothing can be sent.
 */
public class GmailConnection {

	/** To send, and to see whether somebody answered. */
	static final List<String> SCOPES = List.of("https://www.googleapis.com/auth/gmail.send",
			"https://www.googleapis.com/auth/gmail.readonly");

	static final String AUTHORIZE = "https://accounts.google.com/o/oauth2/v2/auth";

	static final String TOKENS = "https://oauth2.googleapis.com";

	static final String API = "https://gmail.googleapis.com";

	private static final String NOT_CONNECTED = "Gmail is not connected. Please connect it on the Settings page.";

	/** {@code refreshToken} is as secret as a password. */
	private record Stored(String email, String refreshToken) {

		@Override
		public String toString() {
			return "Stored[]";
		}

	}

	private record Access(String token, Instant until) {
	}

	private final Path file;

	private final String email;

	private final LoginSettings client;

	private final RestClient tokens;

	private final RestClient api;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	private Access access;

	/** {@code email} is the only mailbox that is accepted. */
	GmailConnection(Path file, String email, LoginSettings client, RestClient tokens, RestClient api, JsonMapper jsonMapper,
			Clock clock) {
		this.file = file;
		this.email = email;
		this.client = client;
		this.tokens = tokens;
		this.api = api;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	boolean connected() {
		return Files.isRegularFile(file);
	}

	/** The page of Google on which the user says yes. {@code state} comes back, and proves that the answer belongs to this browser. */
	String permissionPage(String redirectUri, String state) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("client_id", client.googleClientId());
		values.put("redirect_uri", redirectUri);
		values.put("response_type", "code");
		values.put("scope", String.join(" ", SCOPES));
		// Both are needed to get a token that lasts, also the second time.
		values.put("access_type", "offline");
		values.put("prompt", "consent");
		values.put("login_hint", email);
		values.put("state", state);
		return AUTHORIZE + "?" + values.entrySet()
			.stream()
			.map(value -> value.getKey() + "=" + URLEncoder.encode(value.getValue(), StandardCharsets.UTF_8))
			.collect(Collectors.joining("&"));
	}

	/** Takes the code Google sent back with the user. */
	synchronized void connect(String code, String redirectUri) throws MailException {
		JsonNode answer = tokens(Map.of("grant_type", "authorization_code", "code", code, "redirect_uri", redirectUri));
		// Google lets the user take away single permissions on its page.
		if (!Arrays.asList(answer.path("scope").asString("").split(" ")).containsAll(SCOPES)) {
			throw new MailException(Kind.NOT_NOW, "I need both permissions: to send mails and to see replies. Please try again.");
		}
		String refreshToken = answer.path("refresh_token").asString("");
		String token = answer.path("access_token").asString("");
		if (refreshToken.isEmpty() || token.isEmpty()) {
			throw new MailException(Kind.NOT_NOW, "Google sent no lasting permission. Please try again.");
		}
		String mailbox;
		try {
			mailbox = jsonMapper.readTree(api.get()
				.uri("/gmail/v1/users/me/profile")
				.header("Authorization", "Bearer " + token)
				.retrieve()
				.body(String.class)).path("emailAddress").asString("");
		}
		catch (RestClientException ex) {
			throw new MailException(Kind.NOT_NOW, "Gmail did not answer. Is the Gmail API switched on in the Google project?");
		}
		if (!mailbox.equalsIgnoreCase(email)) {
			throw new MailException(Kind.NOT_NOW, "That is another mailbox. Please choose the one in the settings.");
		}
		write(new Stored(mailbox, refreshToken));
		access = access(answer);
	}

	/** Forgets the permission here. The user can also take it back in the Google account. */
	synchronized void disconnect() {
		access = null;
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	synchronized String accessToken() throws MailException {
		if (!connected()) {
			throw new MailException(Kind.NOT_NOW, NOT_CONNECTED);
		}
		if (access == null || !clock.instant().isBefore(access.until())) {
			access = access(tokens(Map.of("grant_type", "refresh_token", "refresh_token", read().refreshToken())));
		}
		return access.token();
	}

	private JsonNode tokens(Map<String, String> values) throws MailException {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		values.forEach(form::add);
		form.add("client_id", client.googleClientId());
		form.add("client_secret", client.googleClientSecret());
		try {
			return jsonMapper.readTree(tokens.post()
				.uri("/token")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(String.class));
		}
		catch (RestClientResponseException ex) {
			// The permission was taken back or has run out, so the file is of no use any more.
			if (ex.getResponseBodyAsString().contains("invalid_grant")) {
				disconnect();
				throw new MailException(Kind.NOT_NOW, NOT_CONNECTED);
			}
			throw new MailException(Kind.NOT_NOW, "Google did not accept the app (error " + ex.getStatusCode().value() + ").");
		}
		catch (RestClientException ex) {
			throw new MailException(Kind.NOT_NOW, "Google could not be reached.");
		}
	}

	private Access access(JsonNode answer) {
		// A minute less, so that it does not run out on the way.
		return new Access(answer.path("access_token").asString(""),
				clock.instant().plusSeconds(answer.path("expires_in").asInt(0) - 60L));
	}

	private Stored read() {
		try {
			return jsonMapper.readValue(Files.readString(file), Stored.class);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private void write(Stored stored) {
		try {
			Files.createDirectories(file.getParent());
			Path unfinished = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(unfinished, jsonMapper.writeValueAsString(stored));
			Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
