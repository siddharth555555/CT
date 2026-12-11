package com.ct.attachment;

/**
 * What an attachment proves, which also fixes what it hangs on: DELIVERY and BILL on an order line,
 * SIGN_OFF on a stage, PAYMENT_REQUEST on a milestone (enforced by a check constraint too).
 */
public enum AttachmentPurpose {
    /** Photo of material arriving on site (truck, bags, challan). */
    DELIVERY,
    /** The dealer's bill or invoice. */
    BILL,
    /** Photos of a stage's work, e.g. reinforcement before the engineer signs off a pour. */
    SIGN_OFF,
    /** Proof of the work behind a milestone payment request. */
    PAYMENT_REQUEST
}
