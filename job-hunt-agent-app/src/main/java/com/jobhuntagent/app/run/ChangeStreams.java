package com.jobhuntagent.app.run;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Tells open pages that something changed. The news has no content: a page that missed some
 * reads the current state and is right again.
 */
@Component
class ChangeStreams {

	/** The browser reconnects after this, and the login is checked again. */
	private static final Duration MAX_AGE = Duration.ofMinutes(30);

	/** Without traffic, a closed page would not be noticed. */
	private static final Duration HEARTBEAT = Duration.ofSeconds(15);

	/** Agents write several times in a row; one message for all of these is enough. */
	private static final Duration GATHER = Duration.ofMillis(400);

	private final Set<SseEmitter> pages = ConcurrentHashMap.newKeySet();

	private final Semaphore news = new Semaphore(0);

	private final Thread sender = Thread.ofVirtual().name("change-streams").start(this::send);

	SseEmitter open() {
		SseEmitter page = new SseEmitter(MAX_AGE.toMillis());
		page.onCompletion(() -> pages.remove(page));
		page.onTimeout(page::complete);
		page.onError(error -> pages.remove(page));
		pages.add(page);
		news.release();
		return page;
	}

	/** After the commit, because the pages read on other connections. */
	@TransactionalEventListener(fallbackExecution = true)
	void changed(Changed event) {
		news.release();
	}

	/** This event comes before the web server stops, which would otherwise wait for open pages. */
	@EventListener(ContextClosedEvent.class)
	void closeAll() {
		sender.interrupt();
		pages.forEach(SseEmitter::complete);
	}

	@PreDestroy
	void stop() {
		sender.interrupt();
	}

	private void send() {
		try {
			while (true) {
				boolean changed = news.tryAcquire(HEARTBEAT.toMillis(), TimeUnit.MILLISECONDS);
				if (changed) {
					Thread.sleep(GATHER);
					news.drainPermits();
				}
				for (SseEmitter page : pages) {
					try {
						page.send(changed ? SseEmitter.event().name("changed").data("now")
								: SseEmitter.event().comment("still here"));
					}
					catch (IOException | IllegalStateException ex) {
						pages.remove(page);
					}
				}
			}
		}
		catch (InterruptedException ex) {
			// The app is closing.
		}
	}

}
