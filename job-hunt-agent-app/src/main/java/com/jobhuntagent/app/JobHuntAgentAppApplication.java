package com.jobhuntagent.app;

import javax.swing.JOptionPane;

import com.jobhuntagent.app.desktop.DashboardWindow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.web.server.PortInUseException;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
@ConfigurationPropertiesScan
public class JobHuntAgentAppApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(JobHuntAgentAppApplication.class);
		if (!"desktop".equals(System.getProperty("spring.profiles.active"))) {
			application.run(args);
			return;
		}
		// Otherwise Java shows neither an icon nor a message.
		application.setHeadless(false);
		try {
			application.run(args);
		}
		catch (RuntimeException ex) {
			endVisibly(ex);
		}
	}

	/** There is no console that could show why the app did not start. */
	private static void endVisibly(RuntimeException problem) {
		for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
			if (cause instanceof PortInUseException inUse) {
				// It is running already, so the user only wants to see it.
				new DashboardWindow(inUse.getPort()).open();
				System.exit(0);
			}
		}
		JOptionPane.showMessageDialog(null, "Job Hunt Agent could not start.\nThe reason is at the end of this file:\n"
				+ System.getenv("LOCALAPPDATA") + "\\job-hunt-agent\\desktop.log", "Job Hunt Agent", JOptionPane.ERROR_MESSAGE);
		System.exit(1);
	}

}
