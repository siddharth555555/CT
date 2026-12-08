package com.ct.payment.dto;

import com.ct.payment.PaymentKind;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Give exactly one of orderId or milestoneId.
 *
 * @param paidOn defaults to today
 * @param mode   from config key payment.modes, e.g. UPI
 */
public record RecordPaymentRequest(
        @Positive Long orderId,
        @Positive Long milestoneId,

        @NotNull
        @Positive
        @Digits(integer = 12, fraction = 2)
        BigDecimal amount,

        LocalDate paidOn,

        @NotBlank
        @Size(max = 30)
        String mode,

        @NotNull
        PaymentKind kind,

        @Size(max = 100)
        String reference,

        @Size(max = 500)
        String note) {
}
