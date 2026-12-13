package com.ct.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param reason shown to the supplier on their page */
public record HideRequest(@NotBlank @Size(max = 300) String reason) {
}
