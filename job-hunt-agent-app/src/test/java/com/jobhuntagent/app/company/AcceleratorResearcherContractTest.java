package com.jobhuntagent.app.company;

import java.nio.file.Files;
import java.nio.file.Path;

import com.jobhuntagent.app.llm.LlmRequest;
import com.jobhuntagent.app.outreach.Contacts;
import com.jobhuntagent.app.outreach.FakeWork;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.settings.PathSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class AcceleratorResearcherContractTest extends TargetCompanyResearcherContractTest {

	@TempDir
	private Path folder;

	@Autowired
	private TargetCompanies companies;

	@Autowired
	private Contacts contacts;

	private FakeWork work;

	@Override
	TargetCompanyResearcher researcher(String answer) throws Exception {
		Files.writeString(folder.resolve("AI Accelerator 0 - Tracker.txt"), "Run Accelerators 1 and 9, then Accelerator 2.");
		Files.writeString(folder.resolve("AI Accelerator 1 - Companies.txt"), "FIRST");
		Files.writeString(folder.resolve("AI Accelerator 2 - Research.txt"), "SECOND");
		Files.writeString(folder.resolve("AI Accelerator 9 \u2014 Remote.txt"), "NINTH");
		Files.writeString(folder.resolve("AI Accelerator 10 \u2014 Other.txt"), "TENTH");
		return create(answer);
	}

	private TargetCompanyResearcher create(String answer) {
		work = new FakeWork(answer);
		PathSettings paths = Mockito.mock(PathSettings.class);
		Mockito.when(paths.acceleratorsFolder()).thenReturn(folder);
		return new AcceleratorResearcher(paths, new LinkedInSettings("x", 24, 30, 5, 250, 5, 5, 45, 120, 5), work.work, companies, contacts,
				JsonMapper.shared());
	}

	@Test
	void theAcceleratorsItNamesAreSentAlongAndOnlyTheWebIsOpen() throws Exception {
		jdbcClient.sql("INSERT INTO company (name, source) VALUES ('Initech', 'MANUAL')").update();

		researcher(list(COMPANY.formatted("Globex", "https://example.com/news"))).research(1, progress);

		LlmRequest request = work.requests.getFirst();
		assertThat(request.prompt()).contains("Run Accelerators 1", "FIRST", "SECOND", "NINTH", "Initech").doesNotContain("TENTH");
		assertThat(request.tools()).isEqualTo(LlmRequest.WEB_TOOLS);
	}

	@Test
	void withoutTheFileNobodyIsAsked() {
		assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> create("x").research(1, progress))
			.withMessageContaining("Accelerator 0");
		assertThat(work.requests).isEmpty();
	}

}
