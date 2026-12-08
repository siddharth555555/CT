package com.ct.project.dto;

import com.ct.common.PhoneNumbers;
import com.ct.rbac.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Adds a person to a project by phone. They don't need an account yet.
 *
 * @param name optional; used only if this phone number is new
 */
public record AddMemberRequest(
        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone,

        @Size(max = 120)
        String name,

        @NotNull
        Role role) {
}
