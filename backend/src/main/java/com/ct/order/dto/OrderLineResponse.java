package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.order.DeliveryStatus;
import com.ct.order.OrderLine;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * @param amount       quantity x rate; null if no rate
 * @param deliveredOn  date of the latest delivery
 * @param attachments  delivery photos and bills, oldest first
 */
public record OrderLineResponse(Long id, String item, String unit, BigDecimal quantity, BigDecimal rate,
                                BigDecimal amount, BigDecimal deliveredQty, LocalDate deliveredOn,
                                DeliveryStatus deliveryStatus, Long confirmedBy, Instant confirmedAt,
                                String billNo, LocalDate billDate, List<AttachmentResponse> attachments) {

    public static OrderLineResponse from(OrderLine l, List<AttachmentResponse> attachments) {
        return new OrderLineResponse(l.getId(), l.getItem(), l.getUnit(), l.getQuantity(), l.getRate(), l.amount(),
                l.getDeliveredQty(), l.getDeliveredOn(), l.getDeliveryStatus(), l.getConfirmedBy(),
                l.getConfirmedAt(), l.getBillNo(), l.getBillDate(), attachments);
    }
}
