package com.ct.payment.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A supplier's "I received this" on one of their orders. {@code receivedOn} defaults to today. */
public record ReceiptRequest(
        @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
        LocalDate receivedOn,
        @NotBlank @Size(max = 30) String mode,
        @Size(max = 100) String reference,
        @Size(max = 500) String note) {
}
