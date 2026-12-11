package com.ct.project.dto;

import com.ct.common.PhoneNumbers;
import com.ct.project.ContractType;
import com.ct.project.ProjectStatus;
import com.ct.project.ProjectType;
import com.ct.rbac.Role;
import com.ct.stage.PlanSource;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Creates a project, or replaces its details (PUT). name and projectType are required; floors too for NEW_BUILD.
 *
 * @param name       e.g. "Sharma house, Sector 45"
 * @param budget     in rupees, up to 2 decimals
 * @param floors     number of floors, ground = 1; required for NEW_BUILD (drives per-floor stages)
 * @param status     null = PLANNING on create, unchanged on update
 * @param attributes display-only details keyed by names from config key project.attributes,
 *                   e.g. {"CITY": "Gurgaon", "PLOT_SIZE": "200 gaj"}; blank values are dropped
 * @param myRole     create only: OWNER (default) or CONTRACTOR, the creator's role. A contractor becomes
 *                   the site lead. Ignored on update
 * @param ownerPhone create only, with myRole CONTRACTOR: the owner to invite (optional). Ignored otherwise
 * @param ownerName  create only: the owner's name, used if the phone is new
 * @param planSource create only: where the stage plan comes from, STANDARD (default), TEMPLATE (one of the
 *                   creator's saved templates, named by planTemplate), SITE (a copy of planFromProjectId's
 *                   plan) or EMPTY (only HANDOVER). Ignored on update
 * @param planTemplate      create only, with TEMPLATE: the template's name
 * @param planFromProjectId create only, with SITE: a site the creator is on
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

        @PositiveOrZero
        @Digits(integer = 12, fraction = 2)
        BigDecimal contractValue,

        @Positive
        @Max(50)
        Integer floors,

        ProjectStatus status,

        LocalDate startDate,

        LocalDate targetEndDate,

        @Size(max = 20)
        Map<@NotBlank @Size(max = 40) String, @Size(max = 500) String> attributes,

        Role myRole,

        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String ownerPhone,

        @Size(max = 120)
        String ownerName,

        PlanSource planSource,

        @Size(max = 80)
        String planTemplate,

        @Positive
        Long planFromProjectId) {
}
