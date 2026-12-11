package com.ct.stage.dto;

import com.ct.rbac.Role;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * A stage someone adds to a site's plan, or the new details of an existing one.
 *
 * @param name         the stage's name as people on site say it
 * @param role         who does the work (and may move it, besides the owner)
 * @param signoffRole  who must sign off before DONE; null = no sign-off
 * @param waitDays     days after start before DONE (e.g. curing); 0 = none
 * @param floor        add only: 0 = ground floor; null = once for the site
 * @param afterStageId add only: the stage it goes after; null = first in the plan
 */
public record StageRequest(@NotBlank @Size(max = 80) String name,
                           @NotNull Role role,
                           Role signoffRole,
                           @Min(0) @Max(60) int waitDays,
                           @Min(0) @Max(50) Integer floor,
                           @Positive Long afterStageId) {
}
