package com.jobhuntagent.app.sweep;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class JobFingerprintTest {

	@Test
	void isReadable() {
		assertThat(JobFingerprint.of("Globex Pvt. Ltd.", "Sr. Java Technical Lead", "Pune, Maharashtra").value())
			.isEqualTo("globex|java lead technical|pune");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			Globex                | Java Lead            | Pune      | GLOBEX India Private Limited | Java Lead              | Pune
			Globex                | Java Lead            | Pune      | Globex Pvt.Ltd.              | Lead - Java            | Hybrid - Pune (Kharadi)
			Globex                | Java Lead            | Bangalore | Globex L.L.P.                | Senior Java Lead       | Bengaluru, Mumbai
			Globex                | Java Lead            | Remote    | Globex Inc.                  | Java Lead II           | Work from home
			Globex                | Java Lead            | Gurgaon   | Globex, Inc                  | Urgent hiring Java/Lead | Gurugram / Noida
			Globex                | Java Lead            | Bengaluru East | Globex & Co. (Retail & Cards) | Java Lead    | Bangalore
			Globex                | Java Lead            | Pune & Mumbai | Globex                   | Java Lead              | Pune and Mumbai
			Globex                | Java Lead            | Multiple locations | Globex              | Java Lead              | Not stated
			Société Example       | .NET Architect       | Delhi     | Societe Example              | Architect (.Net)       | New Delhi
			Example's             | Node.js Developer    | Pune      | Example\u2019s Corp               | Developer, Node JS     | Pune
			""")
	void sameJobWrittenDifferently(String company, String title, String city, String otherCompany, String otherTitle,
			String otherCity) {
		assertThat(JobFingerprint.of(company, title, city))
			.isEqualTo(JobFingerprint.of(otherCompany, otherTitle, otherCity));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			Globex      | Java Lead       | Pune | Globex         | Java Lead        | Mumbai
			Globex      | Java Lead       | Pune | Globex         | Java Architect   | Pune
			Globex      | Java Developer  | Pune | Globex         | Java Lead        | Pune
			Globex      | C++ Developer   | Pune | Globex         | C# Developer     | Pune
			Globex Bank | Java Lead       | Pune | Globex Cards   | Java Lead        | Pune
			""")
	void differentJobs(String company, String title, String city, String otherCompany, String otherTitle,
			String otherCity) {
		assertThat(JobFingerprint.of(company, title, city))
			.isNotEqualTo(JobFingerprint.of(otherCompany, otherTitle, otherCity));
	}

	@Test
	void nothingIsReducedToNothing() {
		assertThat(JobFingerprint.of("India Co", "Senior", null).value()).isEqualTo("india|senior|");
		assertThat(JobFingerprint.of("(Globex)", "Lead", "India").value()).isEqualTo("globex|lead|");
	}

}
