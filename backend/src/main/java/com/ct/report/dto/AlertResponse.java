package com.ct.report.dto;

import com.ct.report.AlertType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One mismatch to look at. Order fields are set for delivery alerts only.
 *
 * @param quantity OVERUSED: how much more was used than delivered; delivery alerts: the quantity delivered
 * @param since    delivery alerts: the latest delivery date
 */
public record AlertResponse(AlertType type, String item, String unit, BigDecimal quantity, Long orderId,
                            Long lineId, String supplierName, LocalDate since) {
}
