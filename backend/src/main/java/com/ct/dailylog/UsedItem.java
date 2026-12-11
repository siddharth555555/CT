package com.ct.dailylog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/**
 * Material used on site: an item and unit (codes from config supply.items and supply.units, like
 * order lines) and how much. One row of a day's log, and also the shape of usage totals.
 */
@Embeddable
public record UsedItem(
        @Column(name = "item", nullable = false, length = 40) String item,
        @Column(name = "unit", nullable = false, length = 20) String unit,
        @Column(name = "quantity", nullable = false, precision = 12, scale = 3) BigDecimal quantity) {

    /** The key that usage and deliveries are added up by. */
    public String key() {
        return item + "|" + unit;
    }
}
