package com.ct.supplier.dto;

import com.ct.common.PhoneNumbers;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Adds a supplier to a project by phone. They don't need an account.
 *
 * @param name  optional; saved only if this supplier has no name yet
 * @param items item codes from config key supply.items, e.g. ["CEMENT", "SAND"]; merged with any
 *              items already saved for this supplier on this project
 */
public record AddSupplierRequest(
        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone,

        @Size(max = 120)
        String name,

        @NotEmpty
        @Size(max = 20)
        List<@NotBlank @Size(max = 40) String> items) {
}
