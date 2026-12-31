package com.jobhuntagent.app.desktop;

import java.awt.AWTException;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;

import com.jobhuntagent.app.run.RunStarter;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** The icon next to the clock of Windows. Nothing else in the app knows about it. */
@Component
@Profile("desktop")
class DesktopShell {

	private static final Logger log = LoggerFactory.getLogger(DesktopShell.class);

	private static final String NAME = "Job Hunt Agent";

	private final RunStarter runs;

	private final DashboardWindow window;

	private final ConfigurableApplicationContext context;

	private final ApplicationArguments arguments;

	private TrayIcon icon;

	DesktopShell(RunStarter runs, DashboardWindow window, ConfigurableApplicationContext context,
			ApplicationArguments arguments) {
		this.runs = runs;
		this.window = window;
		this.context = context;
		this.arguments = arguments;
	}

	@EventListener(ApplicationReadyEvent.class)
	void show() {
		if (SystemTray.isSupported()) {
			PopupMenu menu = new PopupMenu();
			menu.add(item("Open dashboard", window::open));
			menu.add(item("Trigger today's run", this::trigger));
			menu.addSeparator();
			menu.add(item("Quit", this::quit));
			icon = new TrayIcon(picture(SystemTray.getSystemTray().getTrayIconSize().width), NAME, menu);
			// A double click.
			icon.addActionListener(event -> window.open());
			try {
				SystemTray.getSystemTray().add(icon);
			}
			catch (AWTException ex) {
				log.warn("There is no icon next to the clock", ex);
				icon = null;
			}
		}
		// Started by hand: the user wants to see it. At logon it stays in the background.
		if (!arguments.containsOption("logon")) {
			window.open();
		}
	}

	private void trigger() {
		icon.displayMessage(NAME, runs.startToday() ? "Today's run has started." : "Today's run is going on or done.",
				TrayIcon.MessageType.INFO);
	}

	/** Not on the thread of the menu, which the end of the app waits for. */
	private void quit() {
		new Thread(() -> System.exit(SpringApplication.exit(context)), "quit").start();
	}

	/** Without this the icon would stay until the mouse touches it, and Java would not end. */
	@PreDestroy
	void hide() {
		if (icon != null) {
			SystemTray.getSystemTray().remove(icon);
		}
	}

	private static MenuItem item(String text, Runnable action) {
		MenuItem item = new MenuItem(text);
		item.addActionListener(event -> {
			try {
				action.run();
			}
			catch (RuntimeException ex) {
				log.error("\"{}\" did not work", text, ex);
			}
		});
		return item;
	}

	/** A magnifying glass, drawn in the size that Windows asks for. */
	private static BufferedImage picture(int size) {
		BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D pen = image.createGraphics();
		pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		pen.setColor(new Color(0x0c5a49));
		pen.fillRoundRect(0, 0, size, size, size / 3, size / 3);
		pen.setColor(Color.WHITE);
		pen.setStroke(new BasicStroke(Math.max(1.5f, size / 9f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		int glass = size * 2 / 5;
		pen.drawOval(size / 5, size / 5, glass, glass);
		pen.drawLine(size * 3 / 5, size * 3 / 5, size * 4 / 5, size * 4 / 5);
		pen.dispose();
		return image;
	}

}
