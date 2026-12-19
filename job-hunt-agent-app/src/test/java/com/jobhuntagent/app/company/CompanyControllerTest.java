package com.jobhuntagent.app.company;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.company.CompanyDetails.SignalView;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanySource;
import com.jobhuntagent.domain.CompanyStatus;
import com.jobhuntagent.domain.SmartCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(CompanyController.class)
class CompanyControllerTest {

	private static final CompanyView ACME = new CompanyView(5, "Acme", "FinTech", null, null,
			CompanyBucket.TARGET_IMMEDIATELY, false, new BigDecimal("8.5"), null, null, "Immediate",
			CompanyStatus.TARGET);

	private final MockMvc mockMvc;

	@MockitoBean
	private CompanyQueries queries;

	@Autowired
	CompanyControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void listUsesDefaultsWithoutParameters() throws Exception {
		given(queries.find(null, null, null, 0, 20)).willReturn(new CompanyPage(List.of(ACME), 0, 20, 1));

		mockMvc.perform(get("/api/companies"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalItems").value(1))
			.andExpect(jsonPath("$.items[0].name").value("Acme"))
			.andExpect(jsonPath("$.items[0].signalScore").value(8.5));
	}

	@Test
	void listPassesFiltersAndPagingOn() throws Exception {
		given(queries.find(CompanyBucket.TARGET_IMMEDIATELY, "fin", CompanyStatus.PAUSED, 2, 10))
			.willReturn(new CompanyPage(List.of(), 2, 10, 20));

		mockMvc
			.perform(get("/api/companies").param("bucket", "TARGET_IMMEDIATELY")
				.param("segment", "fin")
				.param("status", "PAUSED")
				.param("page", "2")
				.param("size", "10"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page").value(2))
			.andExpect(jsonPath("$.totalItems").value(20));
	}

	@ParameterizedTest
	@ValueSource(strings = { "bucket=NOPE", "status=NOPE", "page=-1", "size=0", "size=101" })
	void invalidParametersReturn400(String query) throws Exception {
		mockMvc.perform(get("/api/companies?" + query)).andExpect(status().isBadRequest());

		verifyNoInteractions(queries);
	}

	@Test
	void detailsContainTheCompanyFieldsAndItsSignals() throws Exception {
		given(queries.findById(5)).willReturn(Optional.of(new CompanyDetails(ACME, null, null, CompanySource.MANUAL,
				"Some notes", Instant.parse("2026-12-18T03:15:00Z"),
				List.of(new SignalView(SmartCategory.S, "Raised Series C", "https://example.com", null)))));

		mockMvc.perform(get("/api/companies/5"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Acme"))
			.andExpect(jsonPath("$.notes").value("Some notes"))
			.andExpect(jsonPath("$.signals[0].category").value("S"))
			.andExpect(jsonPath("$.signals[0].description").value("Raised Series C"));
	}

	@Test
	void unknownCompanyReturns404() throws Exception {
		mockMvc.perform(get("/api/companies/99")).andExpect(status().isNotFound());
	}

}
