package com.ct.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * A truck logged as it arrives, with no order placed before. Creates a one-line order, already accepted,
 * for exactly what came, and the truck on it.
 *
 * @param supplierId a supplier linked to the project (a supplier logging their own truck: themselves)
 * @param item       code from config key supply.items, e.g. CEMENT
 * @param unit       code from config key supply.units, e.g. BAG
 * @param rate       rupees per unit; optional
 * @param delivery   the truck: quantity, date, location and the bill if it came along
 */
public record TruckArrivedRequest(
        @NotNull Long supplierId,
        @NotBlank @Size(max = 40) String item,
        @NotBlank @Size(max = 20) String unit,
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal rate,
        @NotNull @Valid DeliveryRequest delivery) {
}
