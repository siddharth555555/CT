package com.ct.order.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One truck unloading against an order line. The bill can come with it or later.
 *
 * @param deliveredOn defaults to today
 * @param latitude    where the phone was when recording, with {@code longitude}; both or neither
 * @param billAmount  the bill's total in rupees, GST included
 */
public record DeliveryRequest(
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity,
        LocalDate deliveredOn,
        @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,
        @Size(max = 60) String billNo,
        LocalDate billDate,
        @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal billAmount) {
}
