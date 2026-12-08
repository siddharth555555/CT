package com.ct.milestone.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * @param amount  in rupees
 * @param stageId optional; must be a stage of the same project
 */
public record CreateMilestoneRequest(
        @NotBlank
        @Size(max = 200)
        String title,

        @NotNull
        @Positive
        @Digits(integer = 12, fraction = 2)
        BigDecimal amount,

        @Positive
        Long stageId) {
}
