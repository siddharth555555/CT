package com.ct.milestone;

/**
 * PROPOSED (round n, by owner or payee) -> AGREED (other side accepts; terms locked), DECLINED or
 * WITHDRAWN; while PROPOSED the other side may send changes back, which stays PROPOSED as round n+1.
 * AGREED -> REQUESTED (payee asks for payment) -> APPROVED or REJECTED (owner). A rejected request can be
 * made again.
 */
public enum MilestoneStatus {
    PROPOSED,
    AGREED,
    DECLINED,
    WITHDRAWN,
    REQUESTED,
    APPROVED,
    REJECTED
}
