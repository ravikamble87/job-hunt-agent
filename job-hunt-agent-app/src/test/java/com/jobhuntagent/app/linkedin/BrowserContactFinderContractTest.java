package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.outreach.Contacts;
import org.mockito.Mockito;

import static org.mockito.ArgumentMatchers.any;

class BrowserContactFinderContractTest extends LinkedInContactFinderContractTest {

	@Override
	LinkedInContactFinder finder() {
		Contacts contacts = Mockito.mock(Contacts.class);
		Mockito.when(contacts.save(any())).thenAnswer(call -> {
			saved.add(call.getArgument(0));
			return 1L;
		});
		return new BrowserContactFinder(contacts);
	}

}
