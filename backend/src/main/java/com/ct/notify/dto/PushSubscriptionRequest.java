package com.ct.notify.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What the browser's PushManager gives: the endpoint and its two keys. */
public record PushSubscriptionRequest(
        @NotBlank @Size(max = 1000) @Pattern(regexp = "https://.+", message = "must be an https address")
        String endpoint,
        @NotBlank @Size(max = 200) String p256dh,
        @NotBlank @Size(max = 100) String auth) {
}
