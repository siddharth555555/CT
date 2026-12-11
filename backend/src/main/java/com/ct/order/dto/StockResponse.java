package com.ct.order.dto;

import java.math.BigDecimal;

/**
 * Material position for one item and unit, from the project's live orders and the daily log.
 *
 * @param delivered all recorded deliveries
 * @param confirmed deliveries checked and confirmed on site
 * @param used      total from the daily log (F18)
 * @param inStock   delivered minus used; below zero means more was logged as used than was delivered
 */
public record StockResponse(String item, String unit, BigDecimal ordered, BigDecimal delivered,
                            BigDecimal confirmed, BigDecimal used, BigDecimal inStock) {
}
