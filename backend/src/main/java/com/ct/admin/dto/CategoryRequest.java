package com.ct.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param code CAPITALS, digits or _, like GLASS_ALUMINIUM; fixed once added */
public record CategoryRequest(
        @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Z][A-Z0-9_]*", message = "use CAPITALS, digits or _")
        String code,
        @NotBlank @Size(max = 60) @Pattern(regexp = "[^=|]+", message = "can't contain = or |") String label) {
}
