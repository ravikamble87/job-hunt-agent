package com.jobhuntagent.app.run;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code maxDuration} is the time limit for one attempt; a resume gets the full time again.
 * {@code placeholderPause} slows the practice steps down, so that there is something to watch.
 */
@ConfigurationProperties("app.run")
record RunProperties(Duration maxDuration, Duration placeholderPause) {
}
