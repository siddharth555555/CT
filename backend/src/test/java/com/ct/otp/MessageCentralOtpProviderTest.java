package com.ct.otp;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * The Message Central VerifyNow client against a fake server: no real SMS, no credit spent.
 * Response shapes follow the VerifyNow API docs.
 */
class MessageCentralOtpProviderTest {

    private static final String BASE = "https://mc.test";
    private static final String PHONE = "+919876543210";

    private MockRestServiceServer server;
    private MessageCentralOtpProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new MessageCentralOtpProvider(builder, BASE, "C-TEST", "token-1");
    }

    @Test
    void sendPassesNumberAndTokenAndReturnsVerificationId() {
        server.expect(requestTo(startsWith(BASE + "/verification/v3/send")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("authToken", "token-1"))
                .andExpect(queryParam("customerId", "C-TEST"))
                .andExpect(queryParam("countryCode", "91"))
                .andExpect(queryParam("mobileNumber", "9876543210"))
                .andExpect(queryParam("flowType", "SMS"))
                .andExpect(queryParam("otpLength", "6"))
                .andRespond(withSuccess("""
                        {"responseCode":200,"message":"SUCCESS",
                         "data":{"verificationId":"1234567","mobileNumber":"9876543210","timeout":"60"}}""",
                        MediaType.APPLICATION_JSON));

        assertThat(provider.send(PHONE, 6)).isEqualTo("1234567");
        server.verify();
    }

    @Test
    void sendLimitAndFailureCodes() {
        server.expect(requestTo(startsWith(BASE)))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"responseCode\":800,\"message\":\"MAXIMUM_LIMIT_REACHED\"}"));
        assertThatThrownBy(() -> provider.send(PHONE, 6))
                .isInstanceOf(ApiException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.OTP_LIMIT_REACHED);

        server.reset();
        server.expect(requestTo(startsWith(BASE)))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> provider.send(PHONE, 6))
                .extracting("errorCode").isEqualTo(ErrorCode.OTP_SEND_FAILED);

        server.reset();
        server.expect(requestTo(startsWith(BASE)))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).contentType(MediaType.TEXT_HTML).body("<html>"));
        assertThatThrownBy(() -> provider.send(PHONE, 6))
                .extracting("errorCode").isEqualTo(ErrorCode.OTP_SEND_FAILED);
    }

    @Test
    void checkMapsVerifyNowCodes() {
        server.expect(requestTo(startsWith(BASE + "/verification/v3/validateOtp")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("authToken", "token-1"))
                .andExpect(queryParam("verificationId", "1234567"))
                .andExpect(queryParam("code", "4321"))
                .andRespond(withSuccess("""
                        {"responseCode":200,"message":"SUCCESS",
                         "data":{"verificationStatus":"VERIFICATION_COMPLETED"}}""", MediaType.APPLICATION_JSON));
        assertThat(provider.check("1234567", PHONE, "4321")).isEqualTo(OtpProvider.Result.VALID);

        server.reset();
        server.expect(requestTo(startsWith(BASE)))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"responseCode\":702,\"message\":\"WRONG_OTP_PROVIDED\"}"));
        assertThat(provider.check("1234567", PHONE, "0000")).isEqualTo(OtpProvider.Result.WRONG);

        server.reset();
        server.expect(requestTo(startsWith(BASE)))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"data\":{\"responseCode\":705,\"message\":\"VERIFICATION_EXPIRED\"}}"));
        assertThat(provider.check("1234567", PHONE, "4321")).isEqualTo(OtpProvider.Result.EXPIRED);
    }

    @Test
    void refusesToStartWithoutCredentials() {
        MessageCentralOtpProvider missing = new MessageCentralOtpProvider(RestClient.builder(), BASE, "C-TEST", " ");
        assertThatThrownBy(missing::checkCredentials)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MSGCENTRAL_AUTH_TOKEN");
    }
}
