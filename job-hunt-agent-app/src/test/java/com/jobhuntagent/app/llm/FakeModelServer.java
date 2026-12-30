package com.jobhuntagent.app.llm;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpServer;

/** Answers every request on a free port of this machine, and keeps the last one. */
class FakeModelServer implements AutoCloseable {

	private final HttpServer server;

	volatile int status = 200;

	volatile String reply = "";

	volatile String request;

	volatile String key;

	volatile String path;

	FakeModelServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			key = exchange.getRequestHeaders().getFirst("x-goog-api-key");
			path = exchange.getRequestURI().toString();
			byte[] body = reply.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@Override
	public void close() {
		server.stop(0);
	}

}
