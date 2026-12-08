package com.ct.order.dto;

import java.math.BigDecimal;

/**
 * Material position for one item and unit, from the project's live orders.
 *
 * @param delivered all recorded deliveries
 * @param confirmed deliveries checked and confirmed on site
 */
public record StockResponse(String item, String unit, BigDecimal ordered, BigDecimal delivered,
                            BigDecimal confirmed) {
}
