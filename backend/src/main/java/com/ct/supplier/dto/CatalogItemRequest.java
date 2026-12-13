package com.ct.supplier.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * One catalog item.
 *
 * @param category code from config supply.items
 * @param name     the supplier's own name, e.g. "UltraTech PPC 53 grade"
 * @param unit     code from config supply.units
 * @param rate     rupees per unit with GST; empty = "ask for rate"
 */
public record CatalogItemRequest(
        @NotBlank @Size(max = 40) String category,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 20) String unit,
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal rate,
        @Positive @Digits(integer = 9, fraction = 3) BigDecimal minQty,
        @Size(max = 200) String deliveryNote,
        @Min(0) @Max(60) Integer leadTimeDays) {
}
