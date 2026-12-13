package com.ct.payment.dto;

import com.ct.payment.Payment;
import com.ct.payment.PaymentAck;
import com.ct.payment.PaymentKind;
import com.ct.payment.PaymentState;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * @param recordedBy user id of who entered it
 * @param state      whether the supplier confirmed it (order payments only; milestone ones are CONFIRMED)
 * @param ackNote    the supplier's note when answering, e.g. why it's not received
 * @param batchId    shared by the parts of one lump sum
 */
public record PaymentResponse(Long id, Long orderId, Long milestoneId, BigDecimal amount, LocalDate paidOn,
                              String mode, PaymentKind kind, String reference, String note, Long recordedBy,
                              Instant recordedAt, PaymentState state, String ackNote, String batchId) {

    public static PaymentResponse from(Payment p, PaymentAck ack) {
        return new PaymentResponse(p.getId(),
                p.getOrder() == null ? null : p.getOrder().getId(),
                p.getMilestone() == null ? null : p.getMilestone().getId(),
                p.getAmount(), p.getPaidOn(), p.getMode(), p.getKind(), p.getReference(), p.getNote(),
                p.getCreatedBy(), p.getCreatedAt(), state(p, ack), ack == null ? null : ack.getNote(), p.getBatchId());
    }

    public static PaymentState state(Payment p, PaymentAck ack) {
        if (p.getOrder() == null || (ack != null && ack.getStatus() == com.ct.payment.AckStatus.CONFIRMED)) {
            return PaymentState.CONFIRMED;
        }
        return ack == null ? PaymentState.PENDING : PaymentState.NOT_RECEIVED;
    }
}
