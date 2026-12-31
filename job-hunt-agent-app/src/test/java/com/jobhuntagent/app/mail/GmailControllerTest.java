package com.jobhuntagent.app.mail;

import com.jobhuntagent.app.mail.MailSender.MailException;
import com.jobhuntagent.app.mail.MailSender.MailException.Kind;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(GmailController.class)
class GmailControllerTest {

	private static final String CALLBACK = "http://localhost/api/gmail/callback";

	private final MockMvc mockMvc;

	private final MockHttpSession session = new MockHttpSession();

	@MockitoBean
	private GmailConnection connection;

	@Autowired
	GmailControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void goesToGoogleAndComesBack() throws Exception {
		String state = start();

		mockMvc.perform(get("/api/gmail/callback").param("state", state).param("code", "code-1").session(session))
			.andExpect(redirectedUrl("/settings.html"));
		verify(connection).connect("code-1", CALLBACK);

		// The same answer a second time.
		mockMvc.perform(get("/api/gmail/callback").param("state", state).param("code", "code-1").session(session))
			.andExpect(status().isConflict());
	}

	@Test
	void anAnswerNobodyAskedForIsRefused() throws Exception {
		mockMvc.perform(get("/api/gmail/callback").param("state", "x").param("code", "code-1").session(session))
			.andExpect(status().isConflict());
		start();
		mockMvc.perform(get("/api/gmail/callback").param("state", "x").param("code", "code-1").session(session))
			.andExpect(status().isConflict());

		verify(connection, never()).connect(any(), any());
	}

	@Test
	void theUserCanSayNoAndProblemsAreShown() throws Exception {
		mockMvc.perform(get("/api/gmail/callback").param("state", start()).param("error", "access_denied").session(session))
			.andExpect(status().isConflict());
		willThrow(new MailException(Kind.NOT_NOW, "Another mailbox.")).given(connection).connect(any(), any());
		mockMvc.perform(get("/api/gmail/callback").param("state", start()).param("code", "code-1").session(session))
			.andExpect(status().isConflict());
	}

	@Test
	void disconnects() throws Exception {
		mockMvc.perform(post("/api/gmail/disconnect").with(csrf())).andExpect(status().isNoContent());

		verify(connection).disconnect();
	}

	private String start() throws Exception {
		given(connection.permissionPage(any(), anyString()))
			.willAnswer(call -> "https://accounts.example.com/?state=" + call.getArgument(1));
		return mockMvc.perform(get("/api/gmail/connect").session(session))
			.andExpect(status().isFound())
			.andReturn()
			.getResponse()
			.getRedirectedUrl()
			.replaceFirst(".*state=", "");
	}

}
