package com.jobhuntagent.app.outreach;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.app.settings.OutreachSettings;
import com.jobhuntagent.app.sweep.PortalApply;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Starts the senders in the background: after an approval, on a click, and later for what had to wait. */
@Component
class Dispatcher {

	private static final Logger log = LoggerFactory.getLogger(Dispatcher.class);

	private final OutreachSender messages;

	private final PortalApply applications;

	private final OutreachSettings settings;

	/** One at a time, and one that waits: it sees everything that was approved meanwhile. */
	private final ExecutorService executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1),
			Thread.ofPlatform().name("outreach").factory(), new ThreadPoolExecutor.DiscardPolicy());

	Dispatcher(OutreachSender messages, PortalApply applications, OutreachSettings settings) {
		this.messages = messages;
		this.applications = applications;
		this.settings = settings;
	}

	/** The user has approved something. */
	void approved() {
		if (settings.sendAutomatically()) {
			applications.start();
			send(false);
		}
	}

	/** The user wants it to go out now. The limits and the send window hold all the same. */
	void sendNow() {
		applications.start();
		send(true);
	}

	/**
	 * Messages that waited for the morning, for the daily limit or for Gmail. Applications are
	 * not among them: the daily run sends those.
	 */
	@Scheduled(initialDelay = 2, fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
	void sendWaiting() {
		if (settings.sendAutomatically()) {
			send(false);
		}
	}

	private void send(boolean afterProblem) {
		executor.execute(() -> {
			try {
				messages.send(afterProblem);
			}
			catch (InterruptedException ex) {
				// The app is closing.
			}
			catch (RuntimeException ex) {
				log.error("The messages were not sent", ex);
			}
		});
	}

	/** Gives a message that is just being sent the time to finish. */
	@PreDestroy
	void close() throws InterruptedException {
		messages.stop();
		executor.shutdown();
		if (!executor.awaitTermination(20, TimeUnit.SECONDS)) {
			executor.shutdownNow();
		}
	}

}
