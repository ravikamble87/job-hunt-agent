package com.jobhuntagent.app;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import com.jobhuntagent.app.llm.FakeModels;
import com.jobhuntagent.app.mail.MailSender;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.FileSystemUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Two days with the whole app and a real database. Only the outside is invented: the websites,
 * the models, Gmail and the time.
 */
@WithMockUser
@Import({ TestcontainersConfiguration.class, FakeModels.class, FullDayTest.Outside.class })
@AutoConfigureMockMvc
@SpringBootTest(properties = { "JOBHUNT_CONFIG_DIR=" + FullDayTest.PRIVATE + "/config",
		"jobhunt.paths.private-folder=" + FullDayTest.PRIVATE, "jobhunt.linkedin.min-delay-seconds=1",
		"jobhunt.linkedin.max-delay-seconds=1" })
class FullDayTest {

	/** 2026-12-18, a Friday, at noon in India. */
	private static final Instant FRIDAY = Instant.parse("2026-12-18T06:30:00Z");

	/** A folder like the one of a user. It is made new each time, before the app starts. */
	static final String PRIVATE = "target/full-day/private";

	private static final Path PRIVATE_FOLDER = Path.of(PRIVATE);

	private static final String PORTALS = """
			jobhunt:
			  portals:
			    - {name: alpha, url: "https://alpha.test", searchQueries: [Java Lead], minDelaySeconds: 1, maxDelaySeconds: 1,
			       searchUrl: "https://alpha.test/search?q={query}", apply: {button: Apply},
			       refresh: {url: "https://alpha.test/profile", resumeInput: input, proof: ["Updated on {yyyy-MM-dd}"]}}
			    - {name: beta, url: "https://beta.test", searchQueries: [Java Lead], minDelaySeconds: 1, maxDelaySeconds: 1,
			       searchUrl: "https://beta.test/search?q={query}", apply: {button: Apply}}
			    - {name: linkedin, url: "https://www.linkedin.com", applyMethods: [EASY_APPLY]}
			""";

	@TestConfiguration(proxyBeanMethods = false)
	static class Outside {

		@Bean
		@Primary
		MovedClock movedClock() {
			return new MovedClock();
		}

		@Bean
		@Primary
		FakeWebsites websites(MovedClock clock) {
			return new FakeWebsites(clock);
		}

		@Bean
		@Primary
		FakeMailbox mailbox() {
			return new FakeMailbox();
		}

	}

	/** Goes on like a real one, because the app measures its time limits with it. */
	static class MovedClock extends Clock {

		private volatile Duration distance = Duration.between(Instant.now(), FRIDAY);

		@Override
		public Instant instant() {
			return InstantSource.system().instant().plus(distance);
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException();
		}

	}

	static class FakeMailbox implements MailSender {

		private final List<String> sent = new CopyOnWriteArrayList<>();

		@Override
		public boolean connected() {
			return true;
		}

		@Override
		public String send(String to, String subject, String text) {
			sent.add(to);
			return "t" + sent.size();
		}

		@Override
		public Optional<Reply> findReply(String conversationId) {
			return Optional.of(new Reply("Thanks, but we are not interested.", false));
		}

	}

	/** Before the constructor, which makes Spring start the app. */
	@BeforeAll
	static void createPrivateFolder() throws IOException {
		FileSystemUtils.deleteRecursively(PRIVATE_FOLDER);
		FileSystemUtils.copyRecursively(Path.of("../private.example"), PRIVATE_FOLDER);
		Files.writeString(PRIVATE_FOLDER.resolve("config/portals.yaml"), PORTALS);
		Path input = PRIVATE_FOLDER.resolve("input");
		Files.writeString(input.resolve("AI accelerators/AI Accelerator 0 - Test.txt"), "Find companies.");
		Files.writeString(input.resolve("resume.pdf"), "invented");
		try (XSSFWorkbook workbook = new XSSFWorkbook();
				OutputStream out = Files.newOutputStream(input.resolve("trackers/Job_Search_Tracker.xlsx"))) {
			for (String sheet : List.of("Company Heat Signals|Rank|Company Name|Priority Tier", "Role & Problem Mapping|Rank|Company Name|Role 1",
					"Contact Discovery|Rank|Company Name|Manager Name", "Outreach Tracker|Rank|Company Name|Contact Name|Current Stage",
					"Next Steps|Action ID|Date|Company|Action|Status", "Deep Company Research|Rank|Company|Sources")) {
				String[] parts = sheet.split("\\|");
				Row heads = workbook.createSheet("\u2022 " + parts[0]).createRow(0);
				for (int i = 1; i < parts.length; i++) {
					heads.createCell(i - 1).setCellValue(parts[i]);
				}
			}
			workbook.write(out);
		}
	}

	private final MockMvc mockMvc;

	private final JdbcClient jdbcClient;

	private final FakeWebsites websites;

	private final FakeMailbox mailbox;

	private final MovedClock clock;

	@Autowired
	FullDayTest(MockMvc mockMvc, JdbcClient jdbcClient, FakeWebsites websites, FakeMailbox mailbox, MovedClock clock) {
		this.mockMvc = mockMvc;
		this.jdbcClient = jdbcClient;
		this.websites = websites;
		this.mailbox = mailbox;
		this.clock = clock;
	}

	@Test
	void twoDays() throws Exception {
		runTheDay();

		assertThat(rows("SELECT phase || ' ' || status || ' ' || COALESCE(message, '') FROM run_phase ORDER BY phase"))
			.hasSize(4).allMatch(phase -> phase.contains(" SUCCEEDED "));
		assertThat(websites.uploads).containsExactly("https://alpha.test/profile");
		// Nothing leaves the house before the user says yes.
		assertThat(websites.sent).isEmpty();
		assertThat(mailbox.sent).isEmpty();
		assertThat(rows("SELECT type || ' ' || status FROM action ORDER BY 1")).contains("APPLY PROPOSED", "EMAIL PROPOSED",
				"LINKEDIN_INVITE PROPOSED").allMatch(action -> action.endsWith(" PROPOSED"));
		// The job on two portals is one application; the one on the company's site is left to the user.
		assertThat(rows("SELECT fingerprint FROM action WHERE type = 'APPLY'")).hasSize(1);
		assertThat(call("/api/status").at("/counts/byHand").asInt()).isPositive();
		assertThat(rows("SELECT DISTINCT subject FROM verification")).anyMatch(subject -> subject.startsWith("contact:"))
			.contains("profile:alpha", "post:77");

		approveAll();

		assertThat(websites.sent).filteredOn(it -> it.startsWith("apply ")).hasSize(1);
		assertThat(mailbox.sent).containsExactly("rita@umbrella.test");
		int invitations = (int) websites.sent.stream().filter(it -> it.startsWith("linkedin ")).count();
		assertThat(invitations).isPositive().isLessThanOrEqualTo(5);
		int went = websites.sent.size();

		// Monday: the same jobs are still there, and Rita has said no.
		clock.distance = clock.distance.plus(Duration.ofDays(3));
		runTheDay();
		approveAll();

		assertThat(websites.sent).filteredOn(it -> it.startsWith("apply ")).hasSize(1);
		assertThat(websites.sent).hasSize(went);
		assertThat(mailbox.sent).hasSize(1);
		assertThat(rows("SELECT name FROM contact WHERE do_not_contact_at IS NOT NULL")).containsExactly("Rita");
		assertThat(websites.mistakes).isEmpty();
		assertThat(PRIVATE_FOLDER.resolve("output/Job_Search_Tracker_2026-12-18.xlsx")).exists();
		assertThat(PRIVATE_FOLDER.resolve("output/Job_Search_Tracker_2026-12-21.xlsx")).exists();
	}

	private void runTheDay() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").with(csrf()));
		await(() -> rows("SELECT status FROM daily_run").stream().noneMatch("RUNNING"::equals));
	}

	/** Like the page: the ids of all rows that wait, then "Send now". */
	private void approveAll() throws Exception {
		String ids = rows("SELECT id FROM action WHERE status = 'PROPOSED'").toString();
		mockMvc.perform(post("/api/actions/approve-all").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ids));
		mockMvc.perform(post("/api/actions/send").with(csrf()));
		await(() -> rows("SELECT id FROM action WHERE status IN ('APPROVED', 'SENDING')").isEmpty());
	}

	private JsonNode call(String path) throws Exception {
		return JsonMapper.shared().readTree(mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString());
	}

	private List<String> rows(String sql) {
		return jdbcClient.sql(sql).query((rs, rowNum) -> rs.getString(1)).list();
	}

	private void await(BooleanSupplier done) throws InterruptedException {
		Instant giveUp = Instant.now().plusSeconds(90);
		while (!done.getAsBoolean()) {
			assertThat(Instant.now()).as(() -> "Still open: " + rows("SELECT portal || ' ' || agent || ' ' || status || ' ' || COALESCE(message, activity, '') FROM agent_run")
					+ rows("SELECT type || ' ' || status || ' ' || COALESCE(result, '') FROM action")).isBefore(giveUp);
			Thread.sleep(200);
		}
	}

}
