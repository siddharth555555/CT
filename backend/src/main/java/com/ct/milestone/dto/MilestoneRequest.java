package com.ct.milestone.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Proposes or revises a milestone (payment term).
 *
 * @param payeeUserId the service provider it pays: an active member who isn't an owner
 * @param amount      in rupees
 * @param stageId     optional; payment can be requested only once this stage is DONE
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
        Long stageId) {
}
