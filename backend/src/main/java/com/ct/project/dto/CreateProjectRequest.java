package com.ct.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param name e.g. "Sharma house, Sector 45"
 */
public record CreateProjectRequest(
        @NotBlank
        @Size(max = 200)
        String name) {
}
