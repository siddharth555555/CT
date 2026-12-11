package com.ct.user.dto;

import com.ct.common.PhoneNumbers;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param name  the person's name, shown to everyone they work with
 * @param phone any common Indian mobile format; normalised to +91XXXXXXXXXX
 * @param otp   4 to 8 digits, the code sent by POST /auth/otp/send with purpose SIGNUP
 */
public record SignupRequest(
        @NotBlank
        @Size(max = 120)
        String name,

        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone,

        @NotBlank
        @Pattern(regexp = "^\\d{4,8}$", message = "must be 4 to 8 digits")
        String otp) {
}
