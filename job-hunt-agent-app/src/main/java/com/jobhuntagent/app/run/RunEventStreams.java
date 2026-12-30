package com.jobhuntagent.app.run;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.app.run.RunEventJournal.EventAppended;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Sends the events of a run to open pages. A new event only wakes the stream up; what it
 * sends always comes from the table. So there is no gap and no duplicate between the events
 * before and after a page was opened.
 */
@Component
class RunEventStreams {

	private static final Logger log = LoggerFactory.getLogger(RunEventStreams.class);

	/** The browser reconnects after this, and the login is checked again. */
	private static final Duration MAX_AGE = Duration.ofMinutes(30);

	/** Without traffic, a closed page would not be noticed. */
	private static final Duration HEARTBEAT = Duration.ofSeconds(15);

	private final RunQueries queries;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	private final Set<Stream> streams = ConcurrentHashMap.newKeySet();

	RunEventStreams(RunQueries queries) {
		this.queries = queries;
	}

	/** Sends every event after {@code after}, then each new one as it happens. */
	SseEmitter open(long runId, int after) {
		Stream stream = new Stream(runId, after);
		// First, so that a rejected stream is not left in the set.
		executor.execute(stream::run);
		return stream.emitter;
	}

	/** After the commit, because the streams read on other connections. */
	@TransactionalEventListener(fallbackExecution = true)
	void wakeUp(EventAppended event) {
		streams.stream().filter(stream -> stream.runId == event.runId()).forEach(stream -> stream.news.release());
	}

	/** This event comes before the web server stops, which would otherwise wait for open pages. */
	@EventListener(ContextClosedEvent.class)
	void closeAll() {
		executor.shutdown();
		streams.forEach(Stream::close);
	}

	private class Stream {

		private final long runId;

		private final SseEmitter emitter = new SseEmitter(MAX_AGE.toMillis());

		private final Semaphore news = new Semaphore(0);

		private int lastSeq;

		private volatile boolean closed;

		Stream(long runId, int after) {
			this.runId = runId;
			this.lastSeq = after;
			emitter.onTimeout(this::close);
			emitter.onError(error -> close());
			emitter.onCompletion(this::close);
		}

		void run() {
			streams.add(this);
			// closeAll() may have gone through the set just before this stream was added.
			if (executor.isShutdown()) {
				close();
			}
			try {
				// Tells the browser that it is connected, even when there is no event yet.
				emitter.send(SseEmitter.event().comment("connected"));
				while (!closed) {
					// Before reading: news that arrives while reading ends the wait below at once.
					news.drainPermits();
					sendNewEvents();
					if (!news.tryAcquire(HEARTBEAT.toMillis(), TimeUnit.MILLISECONDS)) {
						emitter.send(SseEmitter.event().comment("still here"));
					}
				}
			}
			catch (IOException | IllegalStateException ex) {
				log.debug("A page watching run {} was closed", runId);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			catch (RuntimeException ex) {
				log.warn("The stream of run {} ended; the browser reconnects", runId, ex);
			}
			finally {
				close();
			}
		}

		private void sendNewEvents() throws IOException {
			for (RunEventView event : queries.findEvents(runId, lastSeq).orElse(List.of())) {
				emitter.send(SseEmitter.event().id(String.valueOf(event.seq())).data(event, MediaType.APPLICATION_JSON));
				lastSeq = event.seq();
			}
		}

		void close() {
			closed = true;
			news.release();
			if (streams.remove(this)) {
				emitter.complete();
			}
		}

	}

}
