package com.jobhuntagent.app.mail;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.settings.LoginSettings;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Answers like the servers of Google, on this computer. */
class FakeGoogle implements AutoCloseable {

	static final LoginSettings CLIENT = new LoginSettings("me@example.com", "client", "client-secret", "x".repeat(32));

	private final HttpServer server;

	final List<String> requests = new ArrayList<>();

	final List<String> messages = new ArrayList<>();

	volatile String mailbox = "me@example.com";

	volatile String scope = String.join(" ", GmailConnection.SCOPES);

	volatile boolean permission = true;

	volatile int sendStatus = 200;

	volatile String sent;

	FakeGoogle() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			String path = exchange.getRequestURI().getPath();
			requests.add(path + " " + body);
			if (path.equals("/token")) {
				answer(exchange, permission ? 200 : 400, permission ? """
						{"access_token": "fake-access", "refresh_token": "fake-refresh", "expires_in": 3600, "scope": "%s"}""".formatted(scope)
						: "{\"error\": \"invalid_grant\"}");
			}
			else if (!"Bearer fake-access".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
				answer(exchange, 401, "{}");
			}
			else if (path.endsWith("/profile")) {
				answer(exchange, 200, "{\"emailAddress\": \"" + mailbox + "\"}");
			}
			else if (path.endsWith("/sendAs")) {
				answer(exchange, 200, "{\"sendAs\": [{\"isPrimary\": true, \"signature\": \"<i>My signature</i>\"}]}");
			}
			else if (path.endsWith("/messages/send")) {
				sent = body;
				if (sendStatus == 0) {
					exchange.close();
					return;
				}
				answer(exchange, sendStatus, "{\"id\": \"m1\", \"threadId\": \"t1\"}");
			}
			else {
				answer(exchange, 200, "{\"messages\": [{\"labelIds\": [\"SENT\"], \"snippet\": \"Hello\"}"
						+ String.join("", messages.stream().map(message -> "," + message).toList()) + "]}");
			}
		});
		server.start();
	}

	private static void answer(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@Override
	public void close() {
		server.stop(0);
	}

}
