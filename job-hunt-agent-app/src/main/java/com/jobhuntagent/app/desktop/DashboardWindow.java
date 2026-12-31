package com.jobhuntagent.app.desktop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import com.jobhuntagent.app.settings.JobHuntSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Opens the pages in a window of their own, without tabs and address. */
@Component
@Profile("desktop")
public class DashboardWindow {

	/** Starts a program. A test puts its own in. */
	interface Starter {

		void start(List<String> command) throws IOException;

	}

	private static final Logger log = LoggerFactory.getLogger(DashboardWindow.class);

	private final int port;

	private final Path edge;

	private final Starter starter;

	@Autowired
	DashboardWindow(JobHuntSettings settings) {
		this(settings.server().port());
	}

	public DashboardWindow(int port) {
		this(port, findEdge(), command -> new ProcessBuilder(command).start());
	}

	/** {@code edge} is null if it is not installed. */
	DashboardWindow(int port, Path edge, Starter starter) {
		this.port = port;
		this.edge = edge;
		this.starter = starter;
	}

	public void open() {
		// Not 127.0.0.1: Google only accepts the host name in the registered redirect address.
		String address = "http://localhost:" + port + "/";
		try {
			starter.start((edge != null) ? List.of(edge.toString(), "--app=" + address)
					// What a click on a link does: the browser of the user.
					: List.of("rundll32", "url.dll,FileProtocolHandler", address));
		}
		catch (IOException ex) {
			log.warn("The window did not open. The address is {}", address, ex);
		}
	}

	private static Path findEdge() {
		return Stream.of("ProgramFiles(x86)", "ProgramFiles")
			.map(System::getenv)
			.filter(Objects::nonNull)
			.map(folder -> Path.of(folder, "Microsoft", "Edge", "Application", "msedge.exe"))
			.filter(Files::exists)
			.findFirst()
			.orElse(null);
	}

}
