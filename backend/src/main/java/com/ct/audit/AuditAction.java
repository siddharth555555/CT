package com.ct.audit;

/** What happened to the target. Clients turn the target + action pair into a sentence. */
public enum AuditAction {
    CREATED,
    UPDATED,
    STARTED,
    COMPLETED,
    ADDED,
    REMOVED,
    STATUS_CHANGED,
    PLANNED,
    SIGNED_OFF,
    PROPOSED,
    COUNTERED,
    ACCEPTED,
    DECLINED,
    WITHDRAWN,
    REQUESTED,
    APPROVED,
    REJECTED,
    PLACED,
    CANCELLED,
    RECORDED,
    CORRECTED,
    CONFIRMED,
    DISPUTED,
    BILL_SET,
    SAVED,
    SKIPPED,
    RESTORED,
    MOVED
}
