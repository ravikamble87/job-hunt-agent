package com.jobhuntagent.app.sweep;

import com.microsoft.playwright.options.AriaRole;
import com.jobhuntagent.app.run.AgentStoppedException;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType.LaunchPersistentContextOptions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The installed Chrome with a profile of its own, so the user's normal windows and sign-ins are
 * never touched. It opens with the first tab and closes with the last one.
 * <p>
 * Playwright allows only the thread that created it, and Chrome only one process per profile.
 * So all portals share one window, and one thread does every call. Portals wait for each
 * other only while a page loads, not during the long pauses between two pages.
 */
class ChromePortalBrowser implements PortalBrowser, AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(ChromePortalBrowser.class);

	/** One per site, because several are visited at the same time. */
	static String keptPage(String host) {
		return "page-not-understood-" + host + ".html";
	}

	private static final double PAGE_TIMEOUT_MS = 30_000;

	private final ExecutorService thread = Executors
		.newSingleThreadExecutor(Thread.ofPlatform().name("portal-browser").daemon().factory());

	private final Path profile;

	private final boolean headless;

	private final double elementTimeoutMs;

	// Used only on the thread above.
	private Playwright playwright;

	private BrowserContext window;

	private int openTabs;

	/** {@code headless} is for tests: portals should see a normal window, and so should the user. */
	ChromePortalBrowser(Path profile, boolean headless, double elementTimeoutMs) {
		this.profile = profile;
		this.headless = headless;
		this.elementTimeoutMs = elementTimeoutMs;
	}

	@Override
	public PortalTab openTab(String portalUrl) throws AgentStoppedException, InterruptedException {
		return openTabToApply(portalUrl);
	}

	@Override
	public ApplyTab openTabToApply(String portalUrl) throws AgentStoppedException, InterruptedException {
		return onThread(() -> {
			if (window == null) {
				openWindow();
			}
			Page page = window.newPage();
			openTabs++;
			return new Tab(page, window, host(portalUrl));
		});
	}

	private void openWindow() throws AgentStoppedException {
		try {
			// Playwright may be left over from a window that the user closed.
			closeWindow();
			protectProfile();
			playwright = Playwright.create(new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
			window = playwright.chromium()
				.launchPersistentContext(profile, new LaunchPersistentContextOptions().setChannel("chrome")
					.setHeadless(headless)
					// Off by default in Playwright, but these are pages from the internet.
					.setChromiumSandbox(true)
					.setAcceptDownloads(false));
			// The user may close the window; the next tab then opens a new one.
			window.onClose(closed -> {
				if (window == closed) {
					window = null;
				}
			});
		}
		catch (PlaywrightException | IOException ex) {
			closeWindow();
			throw new AgentStoppedException(whyNotOpened(firstLine(ex)));
		}
	}

	/** Chrome allows one window per profile and hands a second one over to the first. */
	static String whyNotOpened(String problem) {
		return problem.contains("existing browser session") || problem.contains("already in use")
				? "The Chrome window for signing in is still open. Close the whole window, then start the run again."
				: "Chrome did not open. Is it installed? " + problem;
	}

	/** The folder will hold sign-ins and may be inside a repository. */
	private void protectProfile() throws IOException {
		Files.createDirectories(profile);
		Path ignore = profile.resolve(".gitignore");
		if (!Files.exists(ignore)) {
			Files.writeString(ignore, "*\n");
		}
	}

	private void closeWindow() {
		BrowserContext open = window;
		window = null;
		openTabs = 0;
		try {
			if (open != null) {
				open.close();
			}
			if (playwright != null) {
				playwright.close();
			}
		}
		catch (PlaywrightException ex) {
			// Already gone, for example because the user closed it.
		}
		playwright = null;
	}

	/** Ends Chrome with the app. */
	@Override
	public void close() {
		try {
			thread.submit(this::closeWindow);
		}
		catch (RejectedExecutionException ex) {
			return;
		}
		thread.close();
	}

	private <T> T onThread(Callable<T> work) throws AgentStoppedException, InterruptedException {
		Future<T> result;
		try {
			result = thread.submit(work);
		}
		catch (RejectedExecutionException ex) {
			throw new AgentStoppedException("The app is closing.");
		}
		try {
			// An interrupt ends only the wait. Interrupting Playwright itself would break it.
			return result.get();
		}
		catch (ExecutionException ex) {
			switch (ex.getCause()) {
				case AgentStoppedException stopped -> throw stopped;
				case PlaywrightException failed -> {
					log.warn("The browser had a problem", failed);
					String problem = firstLine(failed);
					throw new AgentStoppedException(problem.contains("has been closed") ? "The Chrome window of the app was closed."
							: "The browser had a problem. " + problem);
				}
				default -> throw new IllegalStateException(ex.getCause());
			}
		}
	}

	/** Also accepts the subdomains, but not the hosts of others. */
	private static String host(String url) {
		return URI.create(url).getHost().replaceFirst("^www\\.", "");
	}

	private static boolean belongsTo(String url, String host) {
		String actual = Optional.ofNullable(URI.create(url).getHost()).orElse("");
		return actual.equals(host) || actual.endsWith("." + host);
	}

	/** Playwright writes "Error {", and then the message in quotes on the next line. */
	private static String firstLine(Exception ex) {
		String message = Optional.ofNullable(ex.getMessage()).orElse("");
		Matcher quoted = Pattern.compile("message='([^\n]*)").matcher(message);
		return quoted.find() ? quoted.group(1) : message.strip().lines().findFirst().orElse("");
	}

	private class Tab implements ApplyTab {

		private final Page page;

		private final BrowserContext owner;

		private final String host;

		private boolean closed;

		Tab(Page page, BrowserContext owner, String host) {
			this.page = page;
			this.owner = owner;
			this.host = host;
		}

		@Override
		public LoadedPage load(String url, String expected) throws AgentStoppedException, InterruptedException {
			// The link comes from a page, which could point anywhere.
			if (!belongsTo(url, host)) {
				throw new IllegalArgumentException("Not a page of " + host);
			}
			return onThread(() -> {
				Response response;
				try {
					response = page.navigate(url, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
						.setTimeout(PAGE_TIMEOUT_MS));
				}
				catch (TimeoutError ex) {
					throw new AgentStoppedException("The site did not answer in time.");
				}
				boolean complete = appears(expected);
				return check((response != null) ? response.status() : 200, complete);
			});
		}

		private LoadedPage check(int status, boolean complete) throws AgentStoppedException {
			String html = page.content();
			if (!belongsTo(page.url(), host)) {
				throw new AgentStoppedException("The site sent the browser to another one, perhaps to sign in.");
			}
			Optional<String> reason = PortalGate.reasonToStop(status, page.url(), html, complete);
			if (reason.isPresent()) {
				throw new AgentStoppedException(reason.get());
			}
			return new LoadedPage(page.url(), html, complete);
		}

		@Override
		public LoadedPage look() throws AgentStoppedException, InterruptedException {
			return onThread(() -> {
				// A click may just be loading the next page, which has no content yet.
				page.waitForLoadState(LoadState.DOMCONTENTLOADED);
				return check(200, true);
			});
		}

		@Override
		public LoadedPage scroll() throws AgentStoppedException, InterruptedException {
			return onThread(() -> {
				page.mouse().wheel(0, 1600);
				// Pages with an area of their own to scroll do not follow the wheel.
				page.evaluate("window.scrollBy(0, 1600)");
				page.waitForTimeout(1500);
				return check(200, true);
			});
		}

		@Override
		public void click(String selector) throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				only(selector).click(new Locator.ClickOptions().setTimeout(elementTimeoutMs));
				return null;
			});
		}

		@Override
		public void type(String selector, String text) throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				only(selector).fill(text, new Locator.FillOptions().setTimeout(elementTimeoutMs));
				return null;
			});
		}

		@Override
		public void clickButton(String words) throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				only(buttons(words)).click(new Locator.ClickOptions().setTimeout(elementTimeoutMs));
				return null;
			});
		}

		@Override
		public int visibleButtons(String words) throws AgentStoppedException, InterruptedException {
			return onThread(() -> visible(buttons(words)).count());
		}

		@Override
		public void upload(String selector, Path file) throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				Locator fields = page.locator("css=" + selector);
				if (fields.count() != 1) {
					throw new AgentStoppedException("The page looks different than expected.");
				}
				fields.setInputFiles(file, new Locator.SetInputFilesOptions().setTimeout(elementTimeoutMs));
				return null;
			});
		}

		@Override
		public void uploadWithButton(String words, Path file) throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				Locator button = only(buttons(words));
				try {
					page.waitForFileChooser(new Page.WaitForFileChooserOptions().setTimeout(elementTimeoutMs), button::click)
						.setFiles(file);
				}
				catch (TimeoutError ex) {
					throw new AgentStoppedException("The button \"" + words + "\" did not ask for a file.");
				}
				return null;
			});
		}

		private Locator buttons(String words) {
			// Chrome reads the pattern, and does not know the \\Q of Java.
			Pattern whole = Pattern.compile("^\\s*" + words.replaceAll("[\\\\^$.|?*+()\\[\\]{}/]", "\\\\$0") + "\\s*$",
					Pattern.CASE_INSENSITIVE);
			return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(whole))
				.or(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(whole)));
		}

		private Locator only(String selector) throws AgentStoppedException {
			return only(page.locator("css=" + selector));
		}

		private static Locator only(Locator all) throws AgentStoppedException {
			Locator visible = visible(all);
			if (visible.count() != 1) {
				throw new AgentStoppedException("The page looks different than expected.");
			}
			return visible;
		}

		private static Locator visible(Locator all) {
			return all.locator("visible=true");
		}

		/** In the folder of the profile, which is private already. The next one of the site replaces it. */
		@Override
		public void keepPage() throws AgentStoppedException, InterruptedException {
			onThread(() -> {
				try {
					Files.writeString(profile.resolve(keptPage(host)), page.content());
				}
				catch (IOException ex) {
					log.warn("The page could not be kept", ex);
				}
				return null;
			});
		}

		private boolean appears(String expected) {
			try {
				page.waitForSelector(expected, new Page.WaitForSelectorOptions().setState(WaitForSelectorState.ATTACHED)
					.setTimeout(elementTimeoutMs));
				return true;
			}
			catch (TimeoutError ex) {
				return false;
			}
		}

		/** Does not wait, so that it also works for an interrupted thread. */
		@Override
		public void close() {
			try {
				thread.submit(() -> {
					// A tab of an earlier window does not count for the current one.
					if (closed || owner != window) {
						return;
					}
					closed = true;
					openTabs--;
					if (openTabs == 0) {
						closeWindow();
						return;
					}
					page.close();
				});
			}
			catch (RejectedExecutionException ex) {
				// The app is closing, and Chrome with it.
			}
		}

	}

}
