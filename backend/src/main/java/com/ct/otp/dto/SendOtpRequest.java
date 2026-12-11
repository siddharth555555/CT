package com.ct.otp.dto;

import com.ct.common.PhoneNumbers;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * @param phone any common Indian mobile format; normalised to +91XXXXXXXXXX
 */
public record SendOtpRequest(
        @NotBlank
        @Pattern(regexp = PhoneNumbers.INPUT_REGEX, message = PhoneNumbers.INPUT_MESSAGE)
        String phone) {
}
