package com.ct.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param name the person's own name; replaces any name someone gave them when inviting them
 */
public record UpdateProfileRequest(
        @NotBlank
        @Size(max = 120)
        String name) {
}
