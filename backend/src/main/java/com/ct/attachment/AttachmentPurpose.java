package com.ct.attachment;

/**
 * What an attachment proves, which also fixes what it hangs on: DELIVERY on a truck (delivery), BILL on an order line,
 * SIGN_OFF on a stage, PAYMENT_REQUEST on a milestone,
 * DAILY_LOG on a day's site log, DOCUMENT on the site itself (enforced by a check constraint too).
 */
public enum AttachmentPurpose {
    /** Photo of one truck's material arriving on site (truck, bags, challan). */
    DELIVERY,
    /** The dealer's bill or invoice. */
    BILL,
    /** Photos of a stage's work, e.g. reinforcement before the engineer signs off a pour. */
    SIGN_OFF,
    /** Proof of the work behind a milestone payment request. */
    PAYMENT_REQUEST,
    /** Site photos for a day's "used today" log. */
    DAILY_LOG,
    /** A paper in the site's document vault (drawing, approval, agreement...); on no item but the site. */
    DOCUMENT
}
