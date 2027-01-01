package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** What every {@link PortalBrowser} has to do, against a small website on this machine. */
abstract class PortalBrowserContractTest {

	private HttpServer server;

	private String site;

	abstract PortalBrowser browser();

	@BeforeEach
	void startSite() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		site = "http://127.0.0.1:" + server.getAddress().getPort();
		page("/jobs", 200, "<div id='late'></div><script>setTimeout(() => late.innerHTML = '<b class=job>Lead</b>', 200)</script>");
		page("/form", 200, "<button id=go onclick='setTimeout(() => out.innerText = field.innerText, 100)'>Go</button>"
				+ "<div id=field contenteditable=true>old</div><p id=out></p><i class=two>1</i><i class=two>2</i>"
				+ "<button id=hidden style='display:none'>No</button>");
		page("/upload", 200, "<input id=cv type=file style='display:none' onchange='out.innerText = \"Got \" + this.files[0].name'>"
				+ "<button onclick='cv.click()'>Replace resume</button><a href='#' onclick='out.innerText = \"Saved\"'> Save </a>"
				+ "<button>Save as (2.0)?</button><p id=out></p>");
		page("/buttons", 200, "<button>Apply</button><a href='#'> apply </a><button style='display:none'>Apply</button>"
				+ "<button>Apply later</button><button style='display:none'>Send</button>");
		page("/empty", 200, "<p>Nothing</p>");
		page("/captcha", 200, "<p>Are you a human?</p>");
		page("/refused", 403, "<p>No</p>");
		server.createContext("/elsewhere", exchange -> {
			exchange.getResponseHeaders().add("Location", site.replace("127.0.0.1", "localhost") + "/empty");
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stopSite() {
		server.stop(0);
	}

	@Test
	void waitsForWhatAScriptAdds() throws Exception {
		try (PortalTab tab = browser().openTab(site)) {
			LoadedPage page = tab.load(site + "/jobs", ".job");

			assertThat(page.complete()).isTrue();
			assertThat(page.html()).contains("Lead");
			assertThat(tab.load(site + "/empty", ".job").complete()).isFalse();
		}
	}

	@Test
	void clicksAndTypesOnlyWhereItIsClear() throws Exception {
		try (ApplyTab tab = browser().openTabToApply(site)) {
			tab.load(site + "/form", "#go");
			tab.type("#field", "Twelve \"years\"");
			tab.click("#go");
			for (int i = 0; i < 50 && !tab.look().html().contains("<p id=\"out\">Twelve"); i++) {
				Thread.sleep(50);
			}
			assertThat(tab.look().html()).contains("<p id=\"out\">Twelve");
			for (String selector : List.of(".two", "#hidden", "#missing")) {
				assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> tab.click(selector));
			}
		}
	}

	@Test
	void countsTheButtonsThatCanBeSeen() throws Exception {
		try (ApplyTab tab = browser().openTabToApply(site)) {
			tab.load(site + "/buttons", "button");

			assertThat(tab.visibleButtons("Apply")).isEqualTo(2);
			assertThat(tab.visibleButtons("apply later")).isEqualTo(1);
			assertThat(tab.visibleButtons("Send")).isZero();
		}
	}

	@Test
	void uploadsAFileInBothWays(@TempDir Path folder) throws Exception {
		Path file = Files.writeString(folder.resolve("cv.pdf"), "test");
		try (ApplyTab tab = browser().openTabToApply(site)) {
			tab.load(site + "/upload", "#cv");
			tab.upload("#cv", file);
			assertThat(tab.look().html()).contains("Got cv.pdf");
			tab.clickButton("save");
			assertThat(tab.look().html()).contains(">Saved<");
			// Chrome does not report the same file a second time.
			tab.uploadWithButton("Replace resume", Files.writeString(folder.resolve("new.pdf"), "test"));
			assertThat(tab.look().html()).contains("Got new.pdf");
			assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> tab.uploadWithButton("save as (2.0)?", file));
			assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> tab.clickButton("Delete"));
			assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> tab.upload("#other", file));
		}
	}

	@Test
	void stopsAtACaptchaARefusalAndAnotherSite() throws Exception {
		try (PortalTab tab = browser().openTab(site)) {
			for (String path : List.of("/captcha", "/refused", "/elsewhere")) {
				assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> tab.load(site + path, ".job"));
			}
			assertThatIllegalArgumentException().isThrownBy(() -> tab.load("https://other.example.com/", ".job"));
			assertThatIllegalArgumentException().isThrownBy(() -> tab.load("file:///C:/", ".job"));
		}
	}

	@Test
	void severalPortalsCanWorkAtOnceAndLaterAgain() throws Exception {
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				results.add(executor.submit(() -> {
					try (PortalTab tab = browser().openTab(site)) {
						return tab.load(site + "/jobs", ".job").complete();
					}
				}));
			}
			for (Future<Boolean> result : results) {
				assertThat(result.get()).isTrue();
			}
		}
		// The window was closed with the last tab, and opens again.
		try (PortalTab tab = browser().openTab(site)) {
			assertThat(tab.load(site + "/jobs", ".job").complete()).isTrue();
		}
	}

	/** True if the page loaded and the browser looked for the element, which is not there. */
	boolean loadsWithout(String selector) throws Exception {
		try (PortalTab tab = browser().openTab(site)) {
			return !tab.load(site + "/empty", selector).complete();
		}
	}

	private void page(String path, int status, String body) {
		byte[] bytes = ("<!DOCTYPE html><html><body>" + body + "</body></html>").getBytes(StandardCharsets.UTF_8);
		server.createContext(path, exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
	}

}
