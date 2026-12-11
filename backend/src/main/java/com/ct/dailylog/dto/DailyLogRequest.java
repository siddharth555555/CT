package com.ct.dailylog.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * The whole day's log: it replaces what was saved before. Send items, a note, or both.
 *
 * @param items material used; one entry per item and unit
 * @param note  e.g. "rain, no work" or what was done
 */
public record DailyLogRequest(
        @Size(max = 50) List<@Valid @NotNull Item> items,
        @Size(max = 500) String note) {

    /**
     * @param item code from config key supply.items, e.g. CEMENT
     * @param unit code from config key supply.units, e.g. BAG
     */
    public record Item(
            @NotBlank @Size(max = 40) String item,
            @NotBlank @Size(max = 20) String unit,
            @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity) {
    }
}
