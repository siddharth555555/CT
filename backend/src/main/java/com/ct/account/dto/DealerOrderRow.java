package com.ct.account.dto;

import com.ct.order.OrderStatus;
import com.ct.payment.dto.PaymentResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One order in a dealer account or statement.
 *
 * @param items    "Cement 100 BAG, Sand 2 TRUCK"
 * @param opening  an opening balance, not a real order
 * @param payable  what may still be paid on it: total - paid - pending; null if the total isn't known
 */
public record DealerOrderRow(Long projectId, String projectName, Long orderId, Instant placedAt,
                             LocalDate expectedOn, OrderStatus status, boolean opening, String items,
                             DealerTotals totals, BigDecimal payable, List<PaymentResponse> payments) {
}
