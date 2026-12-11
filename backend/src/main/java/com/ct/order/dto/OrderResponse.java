package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.order.Buyer;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.payment.PaymentSummary;
import com.ct.payment.dto.PaymentResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * An order with its lines.
 *
 * @param money    total / paid / balance / payment status; null if the caller can't see payments
 * @param billed   total of the bill amounts on its lines; null if none, or if the caller can't see payments
 * @param payments only on the single-order view, and only if the caller can see payments
 * @param boughtBy whose money pays for it
 * @see OrderLineResponse#attachments()
 */
public record OrderResponse(Long id, Long supplierId, String supplierName, String supplierPhone, OrderStatus status,
                            Buyer boughtBy, String notes, List<OrderLineResponse> lines, PaymentSummary money,
                            BigDecimal billed, List<PaymentResponse> payments, Long placedBy, Instant placedAt) {

    /**
     * @param rates         false hides the lines' rates, bill amounts and bill files
     *                      (see {@link com.ct.payment.MoneyAccess#seesRates})
     * @param lineFiles     order line id -> its bill files
     * @param deliveryFiles delivery id -> its photos
     */
    public static OrderResponse from(PurchaseOrder o, PaymentSummary money, List<PaymentResponse> payments,
                                     boolean rates, Map<Long, List<AttachmentResponse>> lineFiles,
                                     Map<Long, List<AttachmentResponse>> deliveryFiles) {
        return new OrderResponse(o.getId(), o.getSupplier().getId(), o.getSupplier().getName(),
                o.getSupplier().getPhone(), o.getStatus(), o.getBoughtBy(), o.getNotes(),
                o.getLines().stream()
                        .map(l -> OrderLineResponse.from(l, rates, lineFiles, deliveryFiles)).toList(), money,
                money == null ? null : o.billed(), payments,
                o.getCreatedBy(), o.getCreatedAt());
    }
}
