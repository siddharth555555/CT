package com.ct.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record BillRequest(@NotBlank @Size(max = 60) String billNo, LocalDate billDate) {
}
