package com.ct.order.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.order.Delivery;
import com.ct.order.DeliveryStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One truck.
 *
 * @param latitude    where it was recorded, with {@code longitude}; null if the phone didn't share it
 * @param attachments its photos, oldest first
 */
public record DeliveryResponse(Long id, BigDecimal quantity, LocalDate deliveredOn, DeliveryStatus status,
                               Long checkedBy, Instant checkedAt, BigDecimal latitude, BigDecimal longitude,
                               Long recordedBy, Instant recordedAt, List<AttachmentResponse> attachments) {

    public static DeliveryResponse from(Delivery d, List<AttachmentResponse> attachments) {
        return new DeliveryResponse(d.getId(), d.getQuantity(), d.getDeliveredOn(), d.getStatus(), d.getCheckedBy(),
                d.getCheckedAt(), d.getLatitude(), d.getLongitude(), d.getCreatedBy(), d.getCreatedAt(), attachments);
    }
}
