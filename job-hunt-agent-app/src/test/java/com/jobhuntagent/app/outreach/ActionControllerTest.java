package com.jobhuntagent.app.outreach;

import java.util.Set;

import com.jobhuntagent.app.mail.MailSender;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(ActionController.class)
class ActionControllerTest {

	private final MockMvc mockMvc;

	@MockitoBean
	private ActionBoard board;

	@MockitoBean
	private Contacts contacts;

	@MockitoBean
	private Dispatcher dispatcher;

	@MockitoBean
	private Outbox outbox;

	@MockitoBean
	private MailSender mail;

	@MockitoBean
	private SendWindow window;

	@Autowired
	ActionControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void approvesTheRowsOfThePage() throws Exception {
		given(board.approve(Set.of(1L, 2L))).willReturn(2);

		mockMvc.perform(post("/api/actions/approve-all").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("[1, 2]"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.approved").value(2));
		verify(dispatcher).approved();
	}

	@Test
	void anotherWebsiteCannotApprove() throws Exception {
		mockMvc.perform(post("/api/actions/1/approve")).andExpect(status().isForbidden());

		verifyNoInteractions(board, dispatcher);
	}

	@Test
	void aRowThatHasChangedIsAConflict() throws Exception {
		mockMvc.perform(post("/api/actions/1/approve").with(csrf())).andExpect(status().isConflict());

		verifyNoInteractions(dispatcher);
	}

	@Test
	void aTextThatIsTooLongIsExplained() throws Exception {
		given(board.edit(1, null, "x")).willThrow(new IllegalArgumentException("Too long."));

		mockMvc.perform(put("/api/actions/1/text").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"x\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Too long."));
	}

	@Test
	void showsTheBoard() throws Exception {
		mockMvc.perform(get("/api/actions")).andExpect(status().isOk()).andExpect(jsonPath("$.gmailConnected").value(false));
	}

}
