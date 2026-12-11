package com.ct.milestone.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Proposes a milestone (payment term), or sends changed terms back as the next round.
 *
 * @param payeeUserId who gets paid; fixed after the first round (a counter must send the same payee)
 * @param stageId     optional stage the payment waits for
 * @param terms       optional free text: what the payment covers, conditions
 * @param note        optional, on a counter: what changed and why
 */
public record MilestoneRequest(
        @NotBlank
        @Size(max = 200)
        String title,
        @NotNull
        @Positive
        @Digits(integer = 12, fraction = 2)
        BigDecimal amount,
        @NotNull
        @Positive
        Long payeeUserId,
        @Positive
        Long stageId,
        @Size(max = 10000)
        String terms,
        @Size(max = 500)
        String note) {
}
