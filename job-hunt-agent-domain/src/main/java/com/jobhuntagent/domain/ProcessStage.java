package com.jobhuntagent.domain;

public enum ProcessStage {
    REFERRAL, RECRUITER_CONTACT, ASSESSMENT, INTERVIEW_SCHEDULED, INTERVIEW_DONE, OFFER, CLOSED;

    public boolean isTerminal(){
        return this == INTERVIEW_DONE || this == CLOSED;
    }
}
