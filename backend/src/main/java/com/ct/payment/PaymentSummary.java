package com.ct.payment;

import java.math.BigDecimal;

/**
 * Money position of an order or milestone.
 *
 * @param total   what's due in full; null if not known yet (an order line without a rate)
 * @param paid    payments that count: for an order, only those its supplier confirmed
 * @param pending order payments recorded but not confirmed by the supplier yet (or marked not received)
 * @param balance total - paid; null if total is unknown
 */
public record PaymentSummary(BigDecimal total, BigDecimal paid, BigDecimal pending, BigDecimal balance,
                             PaymentStatus status) {

    /**
     * @param workDone whether goods were delivered / work approved; payment before that is an advance
     */
    public static PaymentSummary of(BigDecimal total, BigDecimal paid, boolean workDone) {
        return of(total, paid, BigDecimal.ZERO, workDone);
    }

    public static PaymentSummary of(BigDecimal total, BigDecimal paid, BigDecimal pending, boolean workDone) {
        BigDecimal balance = total == null ? null : total.subtract(paid);
        PaymentStatus status;
        if (paid.signum() == 0) {
            status = PaymentStatus.UNPAID;
        } else if (total != null && paid.compareTo(total) >= 0) {
            status = PaymentStatus.PAID;
        } else if (!workDone) {
            status = PaymentStatus.ADVANCE_PAID;
        } else {
            status = PaymentStatus.PARTLY_PAID;
        }
        return new PaymentSummary(total, paid, pending, balance, status);
    }

    /** What may still be paid: the balance less what's waiting for the supplier; null if unknown. */
    public BigDecimal payable() {
        return balance == null ? null : balance.subtract(pending);
    }
}
