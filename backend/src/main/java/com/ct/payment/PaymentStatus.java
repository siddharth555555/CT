package com.ct.payment;

/** Worked out from what's due and what's paid; never stored. */
public enum PaymentStatus {
    UNPAID,
    /** Paid something before any delivery / approval. */
    ADVANCE_PAID,
    PARTLY_PAID,
    PAID
}
