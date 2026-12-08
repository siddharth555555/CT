package com.ct.order.dto;

import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.payment.PaymentSummary;
import com.ct.payment.dto.PaymentResponse;

import java.time.Instant;
import java.util.List;

/**
 * An order with its lines.
 *
 * @param money    total / paid / balance / payment status; null if the caller can't see payments
 * @param payments only on the single-order view, and only if the caller can see payments
 */
public record OrderResponse(Long id, Long supplierId, String supplierName, String supplierPhone, OrderStatus status,
                            String notes, List<OrderLineResponse> lines, PaymentSummary money,
                            List<PaymentResponse> payments, Long placedBy, Instant placedAt) {

    public static OrderResponse from(PurchaseOrder o, PaymentSummary money, List<PaymentResponse> payments) {
        return new OrderResponse(o.getId(), o.getSupplier().getId(), o.getSupplier().getName(),
                o.getSupplier().getPhone(), o.getStatus(), o.getNotes(),
                o.getLines().stream().map(OrderLineResponse::from).toList(), money, payments,
                o.getCreatedBy(), o.getCreatedAt());
    }
}
