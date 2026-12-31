package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.settings.PathSettings;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class SweepConfig {

	/** Creating it does not open Chrome yet. */
	@Bean
	ChromePortalBrowser portalBrowser(PathSettings paths) {
		return new ChromePortalBrowser(paths.browserProfileFolder(), false, 15_000);
	}

}
