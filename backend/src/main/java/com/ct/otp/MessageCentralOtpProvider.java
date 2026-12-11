package com.ct.otp;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Map;

/**
 * Message Central VerifyNow (https://cpaas.messagecentral.com): Message Central creates the code, texts
 * it from its own approved sender (no DLT template of ours needed) and checks it. Active when
 * {@code APP_OTP_PROVIDER=messagecentral}.
 *
 * <p>Needs two env vars, never committed: {@code MSGCENTRAL_CUSTOMER_ID} (Console, API Credentials,
 * Customer ID) and {@code MSGCENTRAL_AUTH_TOKEN} (same page, Generate Auth Token). The app won't start
 * if either is missing. A rejected token (401/403) is logged and the user sees {@code OTP_SEND_FAILED}.
 *
 * <p>Response codes used (VerifyNow API docs): 200 success; 702 wrong code; 700 failed; 703 already
 * verified, 705 expired, 505 unknown verification id; 506 request already exists, 800 limit reached.
 */
@Component
@ConditionalOnProperty(name = "app.otp.provider", havingValue = "messagecentral")
public class MessageCentralOtpProvider implements OtpProvider {

    private static final Logger log = LoggerFactory.getLogger(MessageCentralOtpProvider.class);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final RestClient http;
    private final String customerId;
    private final String authToken;

    @Autowired
    public MessageCentralOtpProvider(@Value("${app.otp.messagecentral.base-url}") String baseUrl,
                                     @Value("${app.otp.messagecentral.customer-id:}") String customerId,
                                     @Value("${app.otp.messagecentral.auth-token:}") String authToken) {
        this(RestClient.builder().requestFactory(timeouts()), baseUrl, customerId, authToken);
    }

    /** For tests: lets a test bind a mock server to the builder. */
    MessageCentralOtpProvider(RestClient.Builder builder, String baseUrl, String customerId, String authToken) {
        this.http = builder.baseUrl(baseUrl).build();
        this.customerId = customerId == null ? "" : customerId.trim();
        this.authToken = authToken == null ? "" : authToken.trim();
    }

    /** Fails startup rather than failing every login later. */
    @PostConstruct
    void checkCredentials() {
        if (customerId.isEmpty() || authToken.isEmpty()) {
            throw new IllegalStateException(
                    "APP_OTP_PROVIDER=messagecentral needs MSGCENTRAL_CUSTOMER_ID and MSGCENTRAL_AUTH_TOKEN");
        }
        log.info("OTP provider is 'messagecentral' (customer {})", mask(customerId));
    }

    @Override
    public String name() {
        return "messagecentral";
    }

    @Override
    public String send(String phone, int codeLength) {
        Map<String, Object> body = call(http.post().uri(uri -> uri.path("/verification/v3/send")
                .queryParam("customerId", customerId)
                .queryParam("countryCode", "91")
                .queryParam("flowType", "SMS")
                .queryParam("mobileNumber", localNumber(phone))
                .queryParam("otpLength", codeLength)
                .build()), "send");
        int code = responseCode(body);
        if (code == 200) {
            Object id = data(body).get("verificationId");
            if (id != null && !id.toString().isBlank()) {
                return id.toString();
            }
        }
        if (code == 506 || code == 800) {
            throw new ApiException(ErrorCode.OTP_LIMIT_REACHED);
        }
        log.error("Message Central send failed: {} {}", code, body.get("message"));
        throw new ApiException(ErrorCode.OTP_SEND_FAILED);
    }

    @Override
    public Result check(String reference, String phone, String code) {
        Map<String, Object> body = call(http.get().uri(uri -> uri.path("/verification/v3/validateOtp")
                .queryParam("customerId", customerId)
                .queryParam("countryCode", "91")
                .queryParam("mobileNumber", localNumber(phone))
                .queryParam("verificationId", reference)
                .queryParam("code", code)
                .build()), "check");
        int responseCode = responseCode(body);
        if (responseCode == 200 && "VERIFICATION_COMPLETED".equals(data(body).get("verificationStatus"))) {
            return Result.VALID;
        }
        return switch (responseCode) {
            case 700, 702 -> Result.WRONG;
            case 505, 703, 705 -> Result.EXPIRED;
            default -> {
                log.error("Message Central check failed: {} {}", responseCode, body.get("message"));
                throw new ApiException(ErrorCode.OTP_SEND_FAILED);
            }
        };
    }

    /** Runs a call and returns its JSON body whatever the HTTP status, since errors carry responseCode. */
    private Map<String, Object> call(RestClient.RequestHeadersSpec<?> request, String what) {
        try {
            Map<String, Object> body = request.header("authToken", authToken).exchange((req, res) -> {
                if (res.getStatusCode().value() == 401 || res.getStatusCode().value() == 403) {
                    log.error("Message Central rejected the auth token on {} (HTTP {}); check MSGCENTRAL_AUTH_TOKEN",
                            what, res.getStatusCode().value());
                    return null;
                }
                return res.bodyTo(JSON);
            });
            if (body == null) {
                throw new ApiException(ErrorCode.OTP_SEND_FAILED);
            }
            return body;
        } catch (RestClientException e) {
            log.error("Message Central {} call failed: {}", what, e.getMessage());
            throw new ApiException(ErrorCode.OTP_SEND_FAILED);
        }
    }

    /** responseCode is at the top level; some error bodies only have it inside data. */
    private static int responseCode(Map<String, Object> body) {
        Object code = body.get("responseCode");
        if (code == null) {
            code = data(body).get("responseCode");
        }
        try {
            return code == null ? -1 : Integer.parseInt(code.toString());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(Map<String, Object> body) {
        return body.get("data") instanceof Map<?, ?> data ? (Map<String, Object>) data : Map.of();
    }

    /** +919876543210 -> 9876543210 (VerifyNow takes the country code separately). */
    private static String localNumber(String phone) {
        return phone.startsWith("+91") ? phone.substring(3) : phone;
    }

    private static String mask(String value) {
        return value.length() <= 4 ? "****" : "****" + value.substring(value.length() - 4);
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }
}
