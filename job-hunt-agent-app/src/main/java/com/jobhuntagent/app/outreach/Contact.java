package com.jobhuntagent.app.outreach;

import com.jobhuntagent.domain.ContactSource;

/**
 * A person who may help with a job. {@code verified} means that the address was seen and not
 * guessed. {@code connected} is null if nobody knows it. {@code id} is null until it is stored.
 */
public record Contact(Long id, String name, String role, String company, String linkedinUrl, String email,
		ContactSource source, boolean verified, Boolean connected) {

	/** Without titles such as "Dr."; the whole name if that leaves nothing. */
	public String firstName() {
		String plain = name.replaceFirst("(?i)^(dr|mr|mrs|ms|prof)\\.?\\s+", "").strip();
		return (plain.isEmpty() ? name : plain).split("\\s+")[0];
	}

}
