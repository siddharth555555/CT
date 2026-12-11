package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.payment.PaymentSummary;
import com.ct.payment.dto.PaymentResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * An order with its lines.
 *
 * @param money    total / paid / balance / payment status; null if the caller can't see payments
 * @param payments only on the single-order view, and only if the caller can see payments
 * @see OrderLineResponse#attachments()
 */
public record OrderResponse(Long id, Long supplierId, String supplierName, String supplierPhone, OrderStatus status,
                            String notes, List<OrderLineResponse> lines, PaymentSummary money,
                            List<PaymentResponse> payments, Long placedBy, Instant placedAt) {

    /** @param files order line id -> its attachments */
    public static OrderResponse from(PurchaseOrder o, PaymentSummary money, List<PaymentResponse> payments,
                                     Map<Long, List<AttachmentResponse>> files) {
        return new OrderResponse(o.getId(), o.getSupplier().getId(), o.getSupplier().getName(),
                o.getSupplier().getPhone(), o.getStatus(), o.getNotes(),
                o.getLines().stream()
                        .map(l -> OrderLineResponse.from(l, files.getOrDefault(l.getId(), List.of()))).toList(), money, payments,
                o.getCreatedBy(), o.getCreatedAt());
    }
}
