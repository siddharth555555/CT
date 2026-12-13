package com.ct.account.dto;

import java.math.BigDecimal;

/**
 * One dealer's money across the sites a statement or account covers.
 *
 * @param ordered   value of the orders (lines without a rate count 0)
 * @param delivered what has arrived is worth (opening balances in full)
 * @param paid      payments the dealer confirmed
 * @param pending   payments recorded but not confirmed yet
 * @param disputed  payments the dealer says they didn't get (part of pending)
 * @param due       delivered - paid; negative means paid ahead (an advance)
 */
public record DealerTotals(BigDecimal ordered, BigDecimal delivered, BigDecimal paid, BigDecimal pending,
                           BigDecimal disputed, BigDecimal due) {

    public static final DealerTotals ZERO = new DealerTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public DealerTotals plus(DealerTotals o) {
        return new DealerTotals(ordered.add(o.ordered), delivered.add(o.delivered), paid.add(o.paid),
                pending.add(o.pending), disputed.add(o.disputed), due.add(o.due));
    }
}
