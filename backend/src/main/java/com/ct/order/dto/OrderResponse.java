package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.common.Dates;
import com.ct.order.Buyer;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.payment.PaymentSummary;
import com.ct.payment.dto.PaymentResponse;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * An order with its lines.
 *
 * @param money    total / paid / balance / payment status; null if the caller can't see payments
 * @param billed   total of the bill amounts on its lines; null if none, or if the caller can't see payments
 * @param payments only on the single-order view, and only if the caller can see payments
 * @param boughtBy whose money pays for it
 * @param expectedOn when the supplier expects to deliver; null if not known
 * @param late       accepted, not fully delivered, and the expected date has passed
 * @param opening    an opening balance brought in for this dealer, not a real order
 * @param site       where to deliver and whom to call: only for the order's own supplier, once accepted
 * @see OrderLineResponse#attachments()
 */
public record OrderResponse(Long id, Long supplierId, String supplierName, String supplierPhone, OrderStatus status,
                            Buyer boughtBy, String notes, List<OrderLineResponse> lines, PaymentSummary money,
                            BigDecimal billed, List<PaymentResponse> payments, Long placedBy, Instant placedAt,
                            LocalDate expectedOn, boolean late, boolean opening, Site site) {

    /** The site's name, address and the phone of who placed the order. */
    public record Site(String name, String address, String phone) {
    }

    /**
     * @param rates         false hides the lines' rates, bill amounts and bill files
     *                      (see {@link com.ct.payment.MoneyAccess#seesRates})
     * @param lineFiles     order line id -> its bill files
     * @param deliveryFiles delivery id -> its photos
     */
    public static OrderResponse from(PurchaseOrder o, PaymentSummary money, List<PaymentResponse> payments,
                                     boolean rates, Map<Long, List<AttachmentResponse>> lineFiles,
                                     Map<Long, List<AttachmentResponse>> deliveryFiles) {
        return from(o, money, payments, rates, lineFiles, deliveryFiles, null);
    }

    public static OrderResponse from(PurchaseOrder o, PaymentSummary money, List<PaymentResponse> payments,
                                     boolean rates, Map<Long, List<AttachmentResponse>> lineFiles,
                                     Map<Long, List<AttachmentResponse>> deliveryFiles, Site site) {
        return new OrderResponse(o.getId(), o.getSupplier().getId(), o.getSupplier().getName(),
                o.getSupplier().getPhone(), o.getStatus(), o.getBoughtBy(), o.getNotes(),
                o.getLines().stream()
                        .map(l -> OrderLineResponse.from(l, rates, lineFiles, deliveryFiles)).toList(), money,
                money == null ? null : o.billed(), payments,
                o.getCreatedBy(), o.getCreatedAt(), o.getExpectedOn(), o.isLate(Dates.today()),
                o.isOpeningBalance(), site);
    }
}
