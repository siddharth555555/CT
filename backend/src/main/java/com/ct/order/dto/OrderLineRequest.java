package com.ct.order.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * @param item code from config key supply.items, e.g. CEMENT
 * @param unit code from config key supply.units, e.g. BAG
 * @param rate rupees per unit; optional if not agreed yet
 * @param itemName optional: the supplier's own name for it, from their catalog
 */
public record OrderLineRequest(
        @NotBlank @Size(max = 40) String item,
        @NotBlank @Size(max = 20) String unit,
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity,
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal rate,
        @Size(max = 120) String itemName) {

    public OrderLineRequest(String item, String unit, BigDecimal quantity, BigDecimal rate) {
        this(item, unit, quantity, rate, null);
    }
}
