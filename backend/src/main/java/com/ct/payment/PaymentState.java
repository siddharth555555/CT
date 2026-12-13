package com.ct.payment;

/** Where a payment stands with the side that receives it. Milestone payments are always CONFIRMED. */
public enum PaymentState {
    /** Waiting for the supplier to say they got it. Doesn't count in balances yet. */
    PENDING,
    CONFIRMED,
    /** The supplier says it didn't arrive. Doesn't count; the payer should check. */
    NOT_RECEIVED
}
