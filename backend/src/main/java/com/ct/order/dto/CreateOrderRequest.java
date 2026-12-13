package com.ct.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * @param supplierId a supplier linked to this project
 * @param expectedOn when it's wanted; defaults to today plus the supplier's usual delivery days (if set)
 */
public record CreateOrderRequest(
        @NotNull @Positive Long supplierId,
        @Size(max = 500) String notes,
        @NotEmpty @Size(max = 50) List<@Valid @NotNull OrderLineRequest> lines,
        LocalDate expectedOn) {

    public CreateOrderRequest(Long supplierId, String notes, List<OrderLineRequest> lines) {
        this(supplierId, notes, lines, null);
    }
}
