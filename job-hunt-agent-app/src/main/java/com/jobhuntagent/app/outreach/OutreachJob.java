package com.jobhuntagent.app.outreach;

/** A good job about which nobody has been written to. {@code authorId} is the person who posted it, or null. */
public record OutreachJob(long id, String title, String company, String location, String stack, int score, Long authorId) {

	/** Stands in place of the company if a post does not name it. So the jobs of two people are never taken for one. */
	public static final String POSTED_BY = "Posted by ";

	/** Such as " at Globex", or nothing if the company is not known. */
	String atCompany() {
		return company.startsWith(POSTED_BY) ? "" : " at " + company;
	}

}
