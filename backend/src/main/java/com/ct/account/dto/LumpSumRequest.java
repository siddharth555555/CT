package com.ct.account.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One payment to a dealer covering several orders; it is split oldest order first.
 *
 * @param projectId optional: only this site's orders
 */
public record LumpSumRequest(
        @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
        LocalDate paidOn,
        @NotBlank @Size(max = 30) String mode,
        @Size(max = 100) String reference,
        @Size(max = 500) String note,
        @Positive Long projectId) {
}
