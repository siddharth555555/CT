package com.ct.milestone;

/**
 * PROPOSED (by owner or payee) -> AGREED (other side accepts) or DECLINED;
 * AGREED -> REQUESTED (payee asks for payment) -> APPROVED or REJECTED (owner). A rejected request can be
 * made again; a declined or agreed milestone can be revised, which makes it PROPOSED again.
 */
public enum MilestoneStatus {
    PROPOSED,
    AGREED,
    DECLINED,
    REQUESTED,
    APPROVED,
    REJECTED
}
