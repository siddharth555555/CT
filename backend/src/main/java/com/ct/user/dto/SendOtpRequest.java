package com.ct.user.dto;

import com.ct.common.PhoneNumbers;
import com.ct.user.CodePurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * @param phone   any common Indian mobile format; normalised to +91XXXXXXXXXX
 * @param purpose LOGIN needs an account for this number; SIGNUP needs the number not to have joined yet
 */
public record SendOtpRequest(
        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone,

        @NotNull
        CodePurpose purpose) {
}
