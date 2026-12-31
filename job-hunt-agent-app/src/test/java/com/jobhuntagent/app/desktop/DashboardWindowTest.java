package com.jobhuntagent.app.desktop;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class DashboardWindowTest {

	private final List<List<String>> started = new ArrayList<>();

	@Test
	void opensEdgeWithoutTabsOrElseTheBrowserOfTheUser() {
		new DashboardWindow(8081, Path.of("msedge.exe"), started::add).open();
		new DashboardWindow(8081, null, started::add).open();

		assertThat(started).containsExactly(List.of("msedge.exe", "--app=http://localhost:8081/"),
				List.of("rundll32", "url.dll,FileProtocolHandler", "http://localhost:8081/"));
	}

	@Test
	void theAppGoesOnWithoutAWindow() {
		assertThatCode(() -> new DashboardWindow(8081, null, command -> {
			throw new IOException("No such program");
		}).open()).doesNotThrowAnyException();
	}

}
