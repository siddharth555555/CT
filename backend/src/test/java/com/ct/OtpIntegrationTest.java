package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sending login codes and the limits on sending and checking them, with the dummy provider.
 * Phones 96100000xx. Tests that change otp.* config put it back.
 */
class OtpIntegrationTest extends ApiTestSupport {

    /** Signs a new number up with the code (these tests use fresh numbers). */
    private ResultActions login(String phone, String otp) throws Exception {
        return mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(loginJson(phone, otp, "Otp test")));
    }

    @Test
    void sendIsPublicAndCodeWorksOnce() throws Exception {
        sendOtp("9610000001", "SIGNUP")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codeLength").value(6))
                .andExpect(jsonPath("$.resendInSeconds").value(60))
                .andExpect(jsonPath("$.expiresInMinutes").value(10));

        login("9610000001", DUMMY_OTP).andExpect(status().isOk());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9610000001", DUMMY_OTP, null)))
                .andExpect(status().isUnauthorized()).andExpect(code("OTP_EXPIRED"));
    }

    @Test
    void loginWithoutSendingIsRejected() throws Exception {
        clearOtp("9610000002");
        login("9610000002", DUMMY_OTP).andExpect(status().isUnauthorized()).andExpect(code("OTP_EXPIRED"));
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        sendOtp("9610000003", "SIGNUP").andExpect(status().isOk());
        jdbc.update("UPDATE otp_challenge SET expires_at = ? WHERE phone = '+919610000003'",
                Timestamp.from(Instant.now().minusSeconds(1)));
        login("9610000003", DUMMY_OTP).andExpect(status().isUnauthorized()).andExpect(code("OTP_EXPIRED"));
    }

    @Test
    void resendWaitsAndHourlyLimitPerPhone() throws Exception {
        String ip = "10.97.0.4";
        clearOtp("9610000004");
        sendOtpRaw("9610000004", "SIGNUP", ip).andExpect(status().isOk());
        sendOtpRaw("9610000004", "SIGNUP", ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(code("OTP_RESEND_TOO_SOON"));

        String wait = config("otp.resend-seconds");
        setConfig("otp.resend-seconds", "0");
        try {
            for (int i = 2; i <= 5; i++) {
                sendOtpRaw("9610000004", "SIGNUP", ip).andExpect(status().isOk());
            }
            sendOtpRaw("9610000004", "SIGNUP", ip)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(code("OTP_LIMIT_REACHED"));
        } finally {
            setConfig("otp.resend-seconds", wait);
            clearOtp("9610000004");
        }
    }

    @Test
    void wrongCodesLockTheCodeUntilANewOneIsSent() throws Exception {
        String max = config("otp.max-attempts");
        setConfig("otp.max-attempts", "2");
        try {
            sendOtp("9610000005", "SIGNUP").andExpect(status().isOk());
            login("9610000005", "000000").andExpect(status().isUnauthorized()).andExpect(code("INVALID_OTP"));
            login("9610000005", "111111").andExpect(status().isUnauthorized()).andExpect(code("INVALID_OTP"));
            login("9610000005", DUMMY_OTP)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(code("OTP_TOO_MANY_ATTEMPTS"));

            sendOtp("9610000005", "SIGNUP").andExpect(status().isOk());
            login("9610000005", DUMMY_OTP).andExpect(status().isOk());
        } finally {
            setConfig("otp.max-attempts", max);
        }
    }

    @Test
    void limitPerIpAcrossPhones() throws Exception {
        String max = config("otp.max-sends-per-ip-hour");
        setConfig("otp.max-sends-per-ip-hour", "2");
        try {
            for (String phone : new String[] {"9610000006", "9610000007", "9610000008"}) {
                clearOtp(phone);
            }
            sendOtpRaw("9610000006", "SIGNUP", "10.97.0.6").andExpect(status().isOk());
            sendOtpRaw("9610000007", "SIGNUP", "10.97.0.6").andExpect(status().isOk());
            sendOtpRaw("9610000008", "SIGNUP", "10.97.0.6")
                    .andExpect(status().isTooManyRequests())
                    .andExpect(code("OTP_LIMIT_REACHED"));
            // Another IP is not affected
            sendOtpRaw("9610000008", "SIGNUP", "10.97.0.7").andExpect(status().isOk());
        } finally {
            setConfig("otp.max-sends-per-ip-hour", max);
        }
    }

    @Test
    void appWideHourlyLimit() throws Exception {
        String max = config("otp.max-sends-per-hour-all");
        clearOtp("9610000009");
        clearOtp("9610000010");
        Long sentThisHour = jdbc.queryForObject(
                "SELECT COUNT(*) FROM otp_challenge WHERE sent_at > ?", Long.class,
                Timestamp.from(Instant.now().minusSeconds(3600)));
        setConfig("otp.max-sends-per-hour-all", String.valueOf(sentThisHour + 1));
        try {
            sendOtpRaw("9610000009", "SIGNUP", "10.97.0.9").andExpect(status().isOk());
            sendOtpRaw("9610000010", "SIGNUP", "10.97.0.10")
                    .andExpect(status().isTooManyRequests())
                    .andExpect(code("OTP_LIMIT_REACHED"));
        } finally {
            setConfig("otp.max-sends-per-hour-all", max);
        }
    }

    @Test
    void sendValidatesPhone() throws Exception {
        mvc.perform(post("/auth/otp/send").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"12ab\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        mvc.perform(post("/auth/otp/send").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"5876543210\",\"purpose\":\"SIGNUP\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_PHONE"));
    }
}
