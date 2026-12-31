package com.jobhuntagent.app.company;

import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.RunEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link TargetCompanyResearcher} has to do. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
abstract class TargetCompanyResearcherContractTest {

	static final String COMPANY = """
			{"name": "%s", "bucket": "MONITOR_CLOSELY", "signalScore": 11, "city": "Pune", "signals": [{"category": "S",
			 "description": "New office", "sourceUrl": "%s"}], "contacts": [{"name": "Kim", "role": "CTO"}]}""";

	@Autowired
	JdbcClient jdbcClient;

	final AgentRunner.Progress progress = Mockito.mock(AgentRunner.Progress.class);

	/** {@code answer} is what the model says; null means that it cannot be reached. */
	abstract TargetCompanyResearcher researcher(String answer) throws Exception;

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("TRUNCATE action, contact CASCADE").update();
		jdbcClient.sql("DELETE FROM company").update();
		Mockito.when(progress.events()).thenReturn(Mockito.mock(RunEvents.class));
	}

	@Test
	void savesCompaniesWithTheirSignalsAndPeople() throws Exception {
		assertThat(researcher(list(COMPANY.formatted("Globex", "https://example.com/news"))).research(1, progress)).isEqualTo(1);

		assertThat(jdbcClient.sql("""
				SELECT concat_ws('|', c.name, c.source, c.signal_score, s.smart_category, s.source_url, p.name, p.verified)
				FROM company c JOIN company_signal s ON s.company_id = c.id JOIN contact p ON p.company = c.name
				""").query(String.class).single()).isEqualTo("Globex|ACCELERATOR_0|10.0|S|https://example.com/news|Kim|f");
	}

	@Test
	void aKnownCompanyIsNotStoredTwice() throws Exception {
		jdbcClient.sql("INSERT INTO company (name, city, source) VALUES ('GLOBEX', 'Mumbai', 'MANUAL')").update();

		researcher(list(COMPANY.formatted("Globex", "https://example.com/news"))).research(1, progress);

		assertThat(jdbcClient.sql("SELECT concat_ws('|', name, city, source, bucket) FROM company").query(String.class).single())
			.isEqualTo("GLOBEX|Mumbai|MANUAL|MONITOR_CLOSELY");
	}

	@Test
	void aCompanyWithoutASourceWasMadeUp() throws Exception {
		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> researcher(list(COMPANY.formatted("Globex", "somewhere"))).research(1, progress));
		assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> researcher(null).research(1, progress));
		assertThat(jdbcClient.sql("SELECT count(*) FROM company").query(Integer.class).single()).isZero();
	}

	@Test
	void notMoreThanTheSettingsAllow() throws Exception {
		String many = String.join(",", IntStream.range(0, 9)
			.mapToObj(i -> COMPANY.formatted("Company " + i, "https://example.com/" + i))
			.toList());

		assertThat(researcher(list(many)).research(1, progress)).isEqualTo(5);
	}

	static String list(String companies) {
		return "{\"companies\": [" + companies + "]}";
	}

}
