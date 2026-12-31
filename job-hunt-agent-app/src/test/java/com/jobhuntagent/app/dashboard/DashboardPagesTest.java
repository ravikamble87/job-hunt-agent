package com.jobhuntagent.app.dashboard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The pages in a real Chrome, with invented answers instead of the app. */
class DashboardPagesTest {

	private static final String HOME = "http://dashboard.test";

	/** Everything from outside could look like this. */
	private static final String EVIL = "<img src=x onerror=window.hacked=true>";

	private static final String ACTIONS = """
			{"actions": [
			  {"id": 1, "type": "EMAIL", "status": "PROPOSED", "subject": "Lead", "text": "Hello %1$s", "warning": "A wrong number.",
			   "contact": {"id": 5, "name": "Kim %1$s", "company": "Globex", "linkedinUrl": "javascript:window.hacked=true"},
			   "jobs": [{"id": 7, "title": "Lead %1$s", "company": "Globex", "url": "javascript:window.hacked=true", "portal": "alpha", "score": 9}]},
			  {"id": 2, "type": "APPLY", "status": "PROPOSED", "jobs": [{"id": 8, "title": "Architect", "company": "Initech", "score": 8}]},
			  {"id": 3, "type": "EMAIL", "status": "APPROVED", "text": "Hi", "waitingFor": "Waiting for the Gmail connection.", "jobs": []}],
			 "gmailConnected": false, "sendTimes": "Monday to Friday", "invitesLeft": 5, "messagesLeft": 5, "mailsLeft": 4}
			""".formatted(EVIL);

	private static Playwright playwright;

	private static Browser browser;

	private final Map<String, String> answers = new ConcurrentHashMap<>(Map.ofEntries(
			Map.entry("/api/status", """
					{"banners": [{"kind": "LOOK_AT_AGENT", "text": "Alpha: Please sign in. %s", "page": "/"},
					  {"kind": "GMAIL", "text": "Gmail is not connected yet.", "page": "/settings.html"}],
					 "counts": {"goodJobs": 4, "toApprove": 2, "approved": 1, "byHand": 3},
					 "limits": [{"name": "Applications", "used": 3, "limit": 100}, {"name": "E-mails", "used": 0, "limit": null}],
					 "costThisMonth": 12.4, "costLimit": 1000,
					 "agents": [{"id": 11, "portal": "alpha", "agent": "PORTAL_SEARCH", "status": "STOPPED", "message": "Please sign in."}]}
					""".formatted(EVIL)),
			Map.entry("/api/phases", """
					[{"phase": "PORTALS", "number": 1, "title": "Job portals", "explanation": "I look for jobs."},
					 {"phase": "CONTACTS_AND_ACTIONS", "number": 4, "title": "Contacts and actions", "explanation": "You decide."}]"""),
			Map.entry("/api/runs/today", """
					{"id": 1, "runDate": "2026-12-18", "status": "PARTIAL", "phases": [{"phase": "PORTALS", "status": "PARTIAL",
					 "message": "Alpha did not work."}], "agents": []}"""),
			Map.entry("/api/runs", "[{\"id\": 1, \"runDate\": \"2026-12-18\", \"status\": \"PARTIAL\", \"startedAt\": \"2026-12-18T03:00:00Z\"}]"),
			Map.entry("/api/runs/1", """
					{"id": 1, "phases": [{"phase": "PORTALS", "status": "PARTIAL", "startedAt": "2026-12-18T03:00:00Z", "message": "Alpha did not work."}],
					 "agents": [{"id": 11, "portal": "alpha", "agent": "PORTAL_SEARCH", "status": "STOPPED", "message": "Sign in."}]}"""),
			Map.entry("/api/agent-runs/11/events", """
					[{"id": 1, "at": "2026-12-18T03:00:00Z", "kind": "PROMPT", "message": "I ask the model.", "detail": {"prompt": "%s"}}]"""
				.formatted(EVIL)),
			Map.entry("/api/checks", """
					{"verdicts": [{"agent": "EMAIL_DRAFTER", "verdict": "FAILED", "problems": ["%1$s"], "checkedBy": "ollama:b", "at": "2026-12-18T03:00:00Z"}],
					 "calls": [{"agent": "EMAIL_DRAFTER", "task": "DRAFT", "model": "ollama:a", "outcome": "SUCCEEDED", "prompt": "%1$s", "reply": "%1$s", "durationMs": 1200}]}"""
				.formatted(EVIL)),
			Map.entry("/api/actions", ACTIONS), Map.entry("/api/actions/1/history", "[{\"status\": \"PROPOSED\", \"at\": \"2026-12-18T03:00:00Z\"}]"),
			Map.entry("/api/actions/3/history", "[]"), Map.entry("/api/contacts", "[{\"id\": 5, \"name\": \"Kim\", \"company\": \"Globex\", \"messages\": 1}]"),
			Map.entry("/api/linkedin/posts", """
					[{"id": 1, "url": "https://www.linkedin.com/feed/update/urn:li:activity:77/", "author": "Kim", "role": "Lead %1$s",
					  "content": "%1$s", "jobId": 7, "score": 9, "foundAt": "2026-12-18T03:00:00Z"}]""".formatted(EVIL)),
			Map.entry("/api/companies", "{\"items\": [{\"id\": 3, \"name\": \"Globex %s\", \"bucket\": \"TARGET_IMMEDIATELY\", \"signalScore\": 8.5}], \"totalItems\": 1}".formatted(EVIL)),
			Map.entry("/api/companies/3", "{\"id\": 3, \"careersUrl\": \"javascript:1\", \"signals\": [{\"description\": \"%s\"}]}".formatted(EVIL)),
			Map.entry("/api/settings", """
					{"settings": [{"section": "apply", "name": "mode", "value": "APPROVE_FIRST", "isDefault": true}],
					 "scorecard": [{"taskType": "DRAFT", "model": "ollama:a", "calls": 3, "checks": 2, "passed": 1}],
					 "paidServices": [{"name": "GEMINI", "allowed": false}], "gmailConnected": false}"""),
			Map.entry("/api/portals/today", """
					{"portals": ["alpha"], "runs": [], "goodFrom": 8, "appliesLeft": 5, "jobs": [{"id": 7, "portal": "alpha",
					 "url": "javascript:window.hacked=true", "title": "Lead %1$s", "company": "Globex", "read": true, "score": 9, "reasons": ["%1$s"],
					 "decision": "CHOSEN"}]}""".formatted(EVIL)),
			Map.entry("/api/actions/approve-all", "{\"approved\": 2}")));

	private final List<String> sent = new CopyOnWriteArrayList<>();

	private final List<String> problems = new CopyOnWriteArrayList<>();

	private Page page;

	@BeforeAll
	static void start() {
		assumeTrue(Stream.of("C:/Program Files/Google/Chrome/Application/chrome.exe", "/opt/google/chrome/chrome")
			.anyMatch(chrome -> Files.exists(Path.of(chrome))), "Chrome is not installed");
		playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
		browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setChannel("chrome"));
	}

	@AfterAll
	static void end() {
		if (playwright != null) {
			playwright.close();
		}
	}

	@BeforeEach
	void open() {
		page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1200, 800));
		page.setDefaultTimeout(5000);
		page.route("**/*", this::answer);
		page.onPageError(problems::add);
		page.onConsoleMessage(message -> {
			if (message.type().equals("error")) {
				problems.add(message.text());
			}
		});
	}

	@AfterEach
	void nothingWentWrong() {
		assertThat(problems).isEmpty();
		assertThat(page.evaluate("window.hacked === undefined")).isEqualTo(true);
		page.close();
	}

	/** Opens everything that can be opened, so that each text from outside is on the screen once. */
	@ParameterizedTest
	@ValueSource(strings = { "/", "/jobs.html", "/posts.html", "/companies.html", "/actions.html", "/actions.html?show=approved", "/actions.html?show=people",
			"/runs.html", "/settings.html", "/help.html" })
	void everyPageShowsItsRowsAndTheirDetails(String path) throws Exception {
		page.navigate(HOME + path);
		PlaywrightAssertions.assertThat(page.locator("#menu a")).hasCount(8);
		PlaywrightAssertions.assertThat(page.locator("#menu a[aria-current=page]")).hasCount(1);
		PlaywrightAssertions.assertThat(page.locator(".banner")).hasCount(2);
		if (path.startsWith("/jobs")) {
			page.locator("#show").selectOption("all");
			page.locator("#jobs button.link").click();
		}
		if (!path.startsWith("/help")) {
			Locator first = page.locator(".row > summary").first();
			first.click();
			PlaywrightAssertions.assertThat(page.locator(".row > .inside").first()).not().isEmpty();
		}
		String folder = System.getenv("DASHBOARD_PICTURES");
		if (folder != null) {
			page.waitForTimeout(200);
			page.screenshot(new Page.ScreenshotOptions().setFullPage(true)
				.setPath(Path.of(folder, path.replaceAll("[^a-z]+", "-") + ".png")));
		}
		assertThat(page.locator("a[href^='javascript']").count()).isZero();
		assertThat(page.locator("img").count()).isZero();
	}

	@Test
	void approveAllSendsOnlyTheRowsOfThePage() {
		page.navigate(HOME + "/actions.html");
		page.locator("#all:enabled").click();

		PlaywrightAssertions.assertThat(page.locator("#note")).containsText("2 things approved");
		assertThat(sent).containsExactly("POST /api/actions/approve-all [1,2]");
	}

	/** Otherwise the old text would go out. */
	@Test
	void whatTheUserTypedIsSavedBeforeItIsApproved() {
		page.navigate(HOME + "/actions.html");
		page.locator(".row > summary").first().click();
		page.locator("textarea").fill("My words");
		page.locator("button:text-is('Approve')").first().click();

		page.waitForCondition(() -> sent.size() == 2);
		assertThat(sent).containsExactly("PUT /api/actions/1/text {\"subject\":\"Lead\",\"text\":\"My words\"}",
				"POST /api/actions/1/approve null");
	}

	@Test
	void aProblemIsShownInWords() {
		page.navigate(HOME + "/actions.html");
		answers.put("/api/actions/1/reject", "409");
		page.locator("button:text-is('Reject')").first().click();

		PlaywrightAssertions.assertThat(page.locator("#note")).containsText("changed in the meantime");
		// Chrome reports each refused request itself.
		problems.removeIf(problem -> problem.contains("409"));
	}

	private void answer(Route route) {
		String path = route.request().url().substring(HOME.length()).replaceFirst("[?#].*", "");
		if (path.equals("/api/changes")) {
			route.fulfill(new Route.FulfillOptions().setContentType("text/event-stream").setBody("retry: 600000\n\n"));
			return;
		}
		if (!route.request().method().equals("GET")) {
			sent.add(route.request().method() + " " + path + " " + route.request().postData());
		}
		if (path.startsWith("/api/")) {
			String body = answers.getOrDefault(path, "");
			boolean refused = body.equals("409");
			route.fulfill(new Route.FulfillOptions().setStatus(refused ? 409 : 200).setContentType("application/json").setBody(refused ? "{}" : body));
			return;
		}
		Path file = Path.of("src/main/resources/static", path.equals("/") ? "index.html" : path.substring(1));
		route.fulfill(Files.exists(file) ? new Route.FulfillOptions().setPath(file) : new Route.FulfillOptions().setStatus(204));
	}

}
