package com.jobhuntagent.app.linkedin;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For the page with the hiring posts. */
@RestController
@RequestMapping("/api/linkedin/posts")
class LinkedInPostController {

	private final LinkedInPosts posts;

	private final Clock clock;

	LinkedInPostController(LinkedInPosts posts, Clock clock) {
		this.posts = posts;
		this.clock = clock;
	}

	@GetMapping
	List<LinkedInPosts.PostView> posts(@RequestParam(defaultValue = "30") int days) {
		return posts.findHiringSince(clock.instant().minus(Duration.ofDays(Math.clamp(days, 1, 365))));
	}

}
