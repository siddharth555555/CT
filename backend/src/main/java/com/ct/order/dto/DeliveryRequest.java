package com.ct.order.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One delivery against an order line. The bill can come with it or later.
 *
 * @param deliveredOn defaults to today
 */
public record DeliveryRequest(
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity,
        LocalDate deliveredOn,
        @Size(max = 60) String billNo,
        LocalDate billDate) {
}
