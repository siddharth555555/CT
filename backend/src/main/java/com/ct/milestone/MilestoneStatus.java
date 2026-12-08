package com.ct.milestone;

/** PENDING -> REQUESTED (contractor) -> APPROVED or REJECTED (owner). A rejected one can be requested again. */
public enum MilestoneStatus {
    PENDING,
    REQUESTED,
    APPROVED,
    REJECTED
}
