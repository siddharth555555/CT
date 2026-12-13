package com.ct.report.dto;

import com.ct.report.AlertType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One mismatch to look at. Order fields are set for truck and bill alerts only.
 *
 * @param quantity   OVERUSED: how much more was used than delivered; truck alerts: that truck's quantity;
 *                   BILL_ABOVE_DELIVERED: the line's delivered quantity
 * @param deliveryId truck alerts only
 * @param since      truck alerts: the truck's date; BILL_ABOVE_DELIVERED: the bill date (may be null)
 * @param amount     BILL_ABOVE_DELIVERED: how many rupees the bill is above the delivered value;
 *                   PAYMENT_NOT_RECEIVED / RECEIPT_WAITING: the payment's amount
 * @param since      also ORDER_LATE: the expected date; payment alerts: the payment date
 */
public record AlertResponse(AlertType type, String item, String unit, BigDecimal quantity, Long orderId,
                            Long lineId, Long deliveryId, String supplierName, LocalDate since, BigDecimal amount) {
}
