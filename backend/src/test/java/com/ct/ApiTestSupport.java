package com.ct;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared setup and helpers for API integration tests. The app runs on an in-memory database built by
 * the real Flyway migrations, shared by all tests, so each test uses its own phone numbers.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class ApiTestSupport {

    protected static final String DUMMY_OTP = "123456";
    /** The start of a JPEG: enough for the type check on uploads. */
    protected static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    /**
     * Sends a code and logs in with the dummy OTP; returns the token. A number with no account yet (or only
     * invited) signs up instead, named "User" plus its last four digits.
     */
    protected String login(String phone) throws Exception {
        String digits = phone.replaceAll("[^0-9]", "");
        String normalized = "+91" + digits.substring(digits.length() - 10);
        boolean joined = !jdbc.queryForList("SELECT 1 FROM app_user WHERE phone = ? AND first_login_at IS NOT NULL",
                normalized).isEmpty();
        String name = joined ? null : "User " + digits.substring(digits.length() - 4);
        sendOtp(phone, joined ? "LOGIN" : "SIGNUP").andExpect(status().isOk());
        String body = mvc.perform(post(joined ? "/auth/login" : "/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(phone, DUMMY_OTP, name)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        clearOtp(phone);
        return JsonPath.read(body, "$.token");
    }

    /**
     * POST /auth/otp/send from an IP of the phone's own, after clearing the phone's earlier sends, so tests
     * that log the same phone in again don't hit the resend wait or the per-IP and app-wide limits.
     */
    protected ResultActions sendOtp(String phone, String purpose) throws Exception {
        clearOtp(phone);
        return sendOtpRaw(phone, purpose, ipFor(phone));
    }

    /** POST /auth/otp/send with no clean-up, for tests of the limits themselves. */
    protected ResultActions sendOtpRaw(String phone, String purpose, String ip) throws Exception {
        return mvc.perform(post("/auth/otp/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"" + phone + "\",\"purpose\":\"" + purpose + "\"}")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }));
    }

    /** Forgets every code sent to a phone (any format), e.g. 9800000001 or +919800000001. */
    protected void clearOtp(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        jdbc.update("DELETE FROM otp_challenge WHERE phone = ?", "+91" + digits.substring(digits.length() - 10));
    }

    private static String ipFor(String phone) {
        int hash = phone.hashCode();
        return "10." + ((hash >> 16) & 0xFF) + "." + ((hash >> 8) & 0xFF) + "." + (hash & 0xFF);
    }

    /** Creates a project as the given user (who becomes OWNER) and returns its id. */
    protected long createProject(String token, String name) throws Exception {
        String body = mvc.perform(post("/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"projectType\":\"NEW_BUILD\",\"floors\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.myRole").value("OWNER"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** Owner adds a member by phone with a role; returns the response body. */
    protected String addMember(String ownerToken, long projectId, String phone, String role) throws Exception {
        return mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    /** POST /projects/{id}/suppliers with the given JSON body. */
    protected ResultActions addSupplier(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/suppliers", projectId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /** Reads a numeric id from a JSON body. */
    protected ResultActions placeOrder(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/orders", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    protected ResultActions orderAction(String token, long projectId, long orderId, String action) throws Exception {
        return mvc.perform(post("/projects/{id}/orders/{oid}/" + action, projectId, orderId)
                .header("Authorization", bearer(token)));
    }

    protected ResultActions deliver(String token, long projectId, long orderId, long lineId, String json)
            throws Exception {
        return mvc.perform(post("/projects/{id}/orders/{oid}/lines/{lid}/delivery", projectId, orderId, lineId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /** The supplier answers a payment: "confirm" or "not-received". */
    protected ResultActions paymentAnswer(String token, long projectId, long paymentId, String action) throws Exception {
        return mvc.perform(post("/projects/{id}/payments/{pid}/" + action, projectId, paymentId)
                .header("Authorization", bearer(token)));
    }

    /** confirm or dispute one truck. */
    protected ResultActions deliveryAction(String token, long projectId, long orderId, long deliveryId, String action)
            throws Exception {
        return mvc.perform(post("/projects/{id}/orders/{oid}/deliveries/{did}/" + action, projectId, orderId, deliveryId)
                .header("Authorization", bearer(token)));
    }

    /** Adds a photo to one truck (confirming a truck needs one). */
    protected void truckPhoto(String token, long projectId, long orderId, long deliveryId) throws Exception {
        mvc.perform(multipart("/projects/{id}/orders/{oid}/deliveries/{did}/attachments", projectId, orderId, deliveryId)
                        .file(new MockMultipartFile("file", "truck.jpg", "image/jpeg", JPEG))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isCreated());
    }

    protected ResultActions pay(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/payments", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /** GET an attachment's file. */
    protected ResultActions download(String token, long projectId, long attachmentId) throws Exception {
        return mvc.perform(get("/projects/{id}/attachments/{aid}/file", projectId, attachmentId)
                .header("Authorization", bearer(token)));
    }

    /** DELETE an attachment (or vault document). */
    protected ResultActions remove(String token, long projectId, long attachmentId) throws Exception {
        return mvc.perform(delete("/projects/{id}/attachments/{aid}", projectId, attachmentId)
                .header("Authorization", bearer(token)));
    }

    /** Reads an app_config value, e.g. to put it back after a test changes it. */
    protected String config(String key) {
        return jdbc.queryForObject("SELECT config_value FROM app_config WHERE config_key = ?", String.class, key);
    }

    protected void setConfig(String key, String value) {
        jdbc.update("UPDATE app_config SET config_value = ? WHERE config_key = ?", value, key);
    }

    protected static long idAt(String body, String path) {
        return ((Number) JsonPath.read(body, path)).longValue();
    }

    protected static String loginJson(String phone, String otp, String name) {
        return name == null
                ? "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\"}"
                : "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\",\"name\":\"" + name + "\"}";
    }

    /** Matches the error response's {@code code} field. */
    protected static ResultMatcher code(String errorCode) {
        return jsonPath("$.code").value(errorCode);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
