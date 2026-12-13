package com.ct.payment.dto;

import com.ct.payment.ReceiptStatus;
import com.ct.payment.SupplierReceipt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** @param paymentId the payment created when the paying side confirmed it */
public record ReceiptResponse(Long id, Long projectId, String projectName, Long orderId, Long supplierId,
                              String supplierName, BigDecimal amount, LocalDate receivedOn, String mode,
                              String reference, String note, ReceiptStatus status, Long paymentId,
                              String decisionNote, Instant at) {

    public static ReceiptResponse from(SupplierReceipt r) {
        return new ReceiptResponse(r.getId(), r.getProject().getId(), r.getProject().getName(),
                r.getOrder().getId(), r.getSupplier().getId(), r.getSupplier().displayName(), r.getAmount(),
                r.getReceivedOn(), r.getMode(), r.getReference(), r.getNote(), r.getStatus(),
                r.getPayment() == null ? null : r.getPayment().getId(), r.getDecisionNote(), r.getCreatedAt());
    }
}
