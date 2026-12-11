package com.ct.report;

/** Kinds of mismatch the owner is warned about (roadmap F23). */
public enum AlertType {
    /** More of an item was logged as used than was delivered. */
    OVERUSED,
    /** The site disputed a truck. */
    DELIVERY_DISPUTED,
    /** A truck has waited longer than {@code alerts.unconfirmed-days} for the site's check. */
    DELIVERY_UNCONFIRMED,
    /** A line's bill amount is more than what was delivered is worth (delivered x rate). */
    BILL_ABOVE_DELIVERED
}
