package com.jobhuntagent.domain;

/**
 * The eight steps of Accelerator 0, the daily brief, in the order they run. The friendly name
 * and the explanation are what the run viewer shows; this is the only place for both.
 */
public enum DailyStep {

    CONNECTIONS(1, "Connections", true, "Checking that everything is plugged in",
            "Before we start, we make sure we can reach your email, your calendar and the other places we need."),
    STATUS_CHECK(2, "Status check", true, "Checking your emails for news",
            "We look for replies from companies: an invitation, a question, or a no."),
    ACTIVE_PROCESSES(3, "Active processes", true, "Looking at the jobs you are already talking about",
            "Some companies are already talking to you. We check what happens next with each of them."),
    ACCELERATORS_1_AND_9(4, "Accelerators 1 and 9", false, "Finding new companies that may need you",
            "We search for companies that look ready to hire someone like you, also for work from home."),
    DEEP_RESEARCH(5, "Deep research", false, "Learning more about the best companies",
            "We read about the most interesting companies, so you know them well before you write to them."),
    CONTACTS(6, "Contacts", false, "Finding the right people to talk to",
            "We work out who at each company is probably looking for someone like you."),
    DEDUPE(7, "Dedupe", true, "Removing things we already have",
            "If something is on the list twice, we keep it only once."),
    NEXT_STEPS(8, "Next steps", true, "Writing your to-do list",
            "We suggest what you could do next. Nothing is sent: you decide.");

    private final int number;
    private final String title;
    private final boolean inActiveOnly;
    private final String friendlyName;
    private final String explanation;

    DailyStep(int number, String title, boolean inActiveOnly, String friendlyName, String explanation) {
        this.number = number;
        this.title = title;
        this.inActiveOnly = inActiveOnly;
        this.friendlyName = friendlyName;
        this.explanation = explanation;
    }

    public int number() {
        return number;
    }

    public String title() {
        return title;
    }

    /** The step in words a child understands. */
    public String friendlyName() {
        return friendlyName;
    }

    /** Answers "What is this step?" in the same simple words. */
    public String explanation() {
        return explanation;
    }

    public boolean runsIn(RunMode mode) {
        return mode == RunMode.FULL || inActiveOnly;
    }
}
