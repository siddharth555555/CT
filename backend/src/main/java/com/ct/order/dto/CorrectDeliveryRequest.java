package com.ct.order.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** The recounted quantity for one truck. */
public record CorrectDeliveryRequest(@NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity) {
}
