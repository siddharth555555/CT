package com.ct.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * @param supplierId a supplier linked to this project
 */
public record CreateOrderRequest(
        @NotNull @Positive Long supplierId,
        @Size(max = 500) String notes,
        @NotEmpty @Size(max = 50) List<@Valid @NotNull OrderLineRequest> lines) {
}
