package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.order.DeliveryStatus;
import com.ct.order.OrderLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * @param amount          quantity x rate; null if no rate
 * @param deliveredAmount delivered x rate; null if no rate
 * @param deliveredOn     date of the latest truck
 * @param deliveryStatus  worked out from the trucks (see {@link OrderLine})
 * @param billAmount      the bill's total; null until entered
 * @param billAboveDelivered the bill asks for more than the delivered value
 * @param deliveries      the trucks, oldest first, each with its photos
 * @param attachments     the bill's files, oldest first
 */
public record OrderLineResponse(Long id, String item, String unit, BigDecimal quantity, BigDecimal rate,
                                BigDecimal amount, BigDecimal deliveredQty, BigDecimal deliveredAmount,
                                LocalDate deliveredOn, DeliveryStatus deliveryStatus, String billNo,
                                LocalDate billDate, BigDecimal billAmount, boolean billAboveDelivered,
                                List<DeliveryResponse> deliveries, List<AttachmentResponse> attachments) {

    /**
     * @param lineFiles     line id -> its bill files
     * @param deliveryFiles delivery id -> its photos
     */
    public static OrderLineResponse from(OrderLine l, Map<Long, List<AttachmentResponse>> lineFiles,
                                         Map<Long, List<AttachmentResponse>> deliveryFiles) {
        return new OrderLineResponse(l.getId(), l.getItem(), l.getUnit(), l.getQuantity(), l.getRate(), l.amount(),
                l.getDeliveredQty(), l.deliveredAmount(), l.getDeliveredOn(), l.getDeliveryStatus(), l.getBillNo(),
                l.getBillDate(), l.getBillAmount(), l.isBillAboveDelivered(),
                l.getDeliveries().stream()
                        .map(d -> DeliveryResponse.from(d, deliveryFiles.getOrDefault(d.getId(), List.of()))).toList(),
                lineFiles.getOrDefault(l.getId(), List.of()));
    }
}
