package com.ct.order.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** @param billAmount the bill's total in rupees as written on it (GST included); optional */
public record BillRequest(@NotBlank @Size(max = 60) String billNo, LocalDate billDate,
                          @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal billAmount) {
}
