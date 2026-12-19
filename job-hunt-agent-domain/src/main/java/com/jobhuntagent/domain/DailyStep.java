package com.jobhuntagent.domain;

/** The eight steps of Accelerator 0, the daily brief, in the order they run. */
public enum DailyStep {

    CONNECTIONS(1, "Connections", true),
    STATUS_CHECK(2, "Status check", true),
    ACTIVE_PROCESSES(3, "Active processes", true),
    ACCELERATORS_1_AND_9(4, "Accelerators 1 and 9", false),
    DEEP_RESEARCH(5, "Deep research", false),
    CONTACTS(6, "Contacts", false),
    DEDUPE(7, "Dedupe", true),
    NEXT_STEPS(8, "Next steps", true);

    private final int number;
    private final String title;
    private final boolean inActiveOnly;

    DailyStep(int number, String title, boolean inActiveOnly) {
        this.number = number;
        this.title = title;
        this.inActiveOnly = inActiveOnly;
    }

    public int number() {
        return number;
    }

    public String title() {
        return title;
    }

    public boolean runsIn(RunMode mode) {
        return mode == RunMode.FULL || inActiveOnly;
    }
}
