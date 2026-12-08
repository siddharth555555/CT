package com.ct.user.dto;

import com.ct.common.PhoneNumbers;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param phone any common Indian mobile format; normalised to +91XXXXXXXXXX
 * @param otp   4 to 8 digits (for now, the dummy OTP from app_config)
 * @param name  optional; saved on first login only
 */
public record LoginRequest(
        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone,

        @NotBlank
        @Pattern(regexp = "^\\d{4,8}$", message = "must be 4 to 8 digits")
        String otp,

        @Size(max = 120)
        String name) {
}
