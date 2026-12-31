package com.jobhuntagent.app.run;

/** For adapters outside of the web, such as the icon next to the clock. */
public interface RunStarter {

	/** Starts or resumes the run of today, as the button does. Returns false if it is going on or done. */
	boolean startToday();

}
