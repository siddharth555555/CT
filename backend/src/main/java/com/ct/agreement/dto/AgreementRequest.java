package com.ct.agreement.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Proposes an agreement, or sends changed terms back as the next round.
 *
 * @param partyUserId the non-owner member it is with; required to propose, ignored on a counter
 * @param amount      optional total value
 * @param note        optional, on a counter: what changed and why
 */
public record AgreementRequest(
        @Positive
        Long partyUserId,
        @NotBlank
        @Size(max = 200)
        String title,
        @NotBlank
        @Size(max = 10000)
        String terms,
        @Positive
        @Digits(integer = 12, fraction = 2)
        BigDecimal amount,
        @Size(max = 500)
        String note) {
}
