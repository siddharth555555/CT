package com.ct.report;

/** Kinds of mismatch the owner is warned about (roadmap F23). */
public enum AlertType {
    /** More of an item was logged as used than was delivered. */
    OVERUSED,
    /** The site disputed a recorded delivery. */
    DELIVERY_DISPUTED,
    /** A recorded delivery has waited longer than {@code alerts.unconfirmed-days} for the site's check. */
    DELIVERY_UNCONFIRMED
}
