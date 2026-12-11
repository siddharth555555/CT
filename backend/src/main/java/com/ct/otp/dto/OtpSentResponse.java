package com.ct.otp.dto;

/**
 * @param codeLength       digits in the code that was sent, for the input box
 * @param resendInSeconds  wait before "Resend code" works
 * @param expiresInMinutes how long the code works
 */
public record OtpSentResponse(int codeLength, int resendInSeconds, int expiresInMinutes) {
}
