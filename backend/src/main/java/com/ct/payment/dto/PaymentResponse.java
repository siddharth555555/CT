package com.ct.payment.dto;

import com.ct.payment.Payment;
import com.ct.payment.PaymentKind;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * @param recordedBy user id of who entered it
 */
public record PaymentResponse(Long id, Long orderId, Long milestoneId, BigDecimal amount, LocalDate paidOn,
                              String mode, PaymentKind kind, String reference, String note, Long recordedBy,
                              Instant recordedAt) {

    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(),
                p.getOrder() == null ? null : p.getOrder().getId(),
                p.getMilestone() == null ? null : p.getMilestone().getId(),
                p.getAmount(), p.getPaidOn(), p.getMode(), p.getKind(), p.getReference(), p.getNote(),
                p.getCreatedBy(), p.getCreatedAt());
    }
}
