package com.ct.project.dto;

import com.ct.project.ContractType;
import com.ct.project.ProjectStatus;
import com.ct.project.ProjectType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Creates a project, or replaces its details (PUT). Only name and projectType are required.
 *
 * @param name       e.g. "Sharma house, Sector 45"
 * @param budget     in rupees, up to 2 decimals
 * @param status     null = PLANNING on create, unchanged on update
 * @param attributes display-only details keyed by names from config key project.attributes,
 *                   e.g. {"CITY": "Gurgaon", "PLOT_SIZE": "200 gaj"}; blank values are dropped
 */
public record ProjectRequest(
        @NotBlank
        @Size(max = 200)
        String name,

        @NotNull
        ProjectType projectType,

        ContractType contractType,

        @PositiveOrZero
        @Digits(integer = 12, fraction = 2)
        BigDecimal budget,

        ProjectStatus status,

        LocalDate startDate,

        LocalDate targetEndDate,

        @Size(max = 20)
        Map<@NotBlank @Size(max = 40) String, @Size(max = 500) String> attributes) {
}
