package com.ct;

import com.ct.common.ErrorCode;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end checks of login, tokens, validation, project roles and config-driven permissions,
 * against an in-memory database built by the real Flyway migrations.
 * Each test uses its own phone numbers because the database is shared.
 */
class AuthAndAccessIntegrationTest extends ApiTestSupport {

    // ---------- login and tokens ----------

    @Test
    void signupWithDummyOtpCreatesUserAndReturnsToken() throws Exception {
        sendOtp("9800000001", "SIGNUP").andExpect(status().isOk());
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000001", DUMMY_OTP, "Asha")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.phone").value("+919800000001"))
                .andExpect(jsonPath("$.user.name").value("Asha"));
    }

    @Test
    void loginNeedsAnAccountAndSendsNoCodeWithout() throws Exception {
        sendOtp("9800000020", "LOGIN")
                .andExpect(status().isNotFound())
                .andExpect(code("ACCOUNT_NOT_FOUND"));
        Long codes = jdbc.queryForObject("SELECT COUNT(*) FROM otp_challenge WHERE phone = '+919800000020'", Long.class);
        org.assertj.core.api.Assertions.assertThat(codes).isZero();

        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000020", DUMMY_OTP, null)))
                .andExpect(status().isNotFound())
                .andExpect(code("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void signupIsRefusedOnceTheNumberHasJoined() throws Exception {
        login("9800000021");
        sendOtp("9800000021", "SIGNUP")
                .andExpect(status().isConflict())
                .andExpect(code("ACCOUNT_EXISTS"));
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000021", DUMMY_OTP, "Someone")))
                .andExpect(status().isConflict())
                .andExpect(code("ACCOUNT_EXISTS"));

        sendOtp("9800000021", "LOGIN").andExpect(status().isOk());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000021", DUMMY_OTP, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.name").value("User 0021"));
    }

    @Test
    void invitedPersonCanSignUpWithTheirOwnName() throws Exception {
        String owner = login("9800000022");
        long projectId = createProject(owner, "Invite signup house");
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9800000023\",\"role\":\"CONTRACTOR\",\"name\":\"Raju\"}"))
                .andExpect(status().isCreated());

        sendOtp("9800000023", "SIGNUP").andExpect(status().isOk());
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000023", DUMMY_OTP, "Rajesh Kumar")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.name").value("Rajesh Kumar"));
        mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[?(@.phone == '+919800000023')].joined").value(true));
    }

    @Test
    void invitedPersonCanLogInAndSetTheirName() throws Exception {
        String owner = login("9800000024");
        long projectId = createProject(owner, "Invite login house");
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9800000025\",\"role\":\"CONTRACTOR\"}"))
                .andExpect(status().isCreated());

        sendOtp("9800000025", "LOGIN").andExpect(status().isOk());
        String body = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000025", DUMMY_OTP, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.name").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");

        mvc.perform(put("/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  Suresh  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Suresh"));
        mvc.perform(put("/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
    }

    @Test
    void signupNeedsAName() throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000026", DUMMY_OTP, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("name must not be blank"));
    }

    @Test
    void sendNeedsAPurpose() throws Exception {
        mvc.perform(post("/auth/otp/send").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9800000027\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("purpose must not be null"));
    }

    @Test
    void wrongOtpIsRejected() throws Exception {
        sendOtp("9800000002", "SIGNUP").andExpect(status().isOk());
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000002", "000000", "Bina")))
                .andExpect(status().isUnauthorized())
                .andExpect(code("INVALID_OTP"));
    }

    @Test
    void invalidPhoneIsRejected() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("12345", DUMMY_OTP, null)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));

        // Right shape, but Indian mobiles start with 6-9
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("5876543210", DUMMY_OTP, null)))
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_PHONE"));
    }

    @Test
    void meRequiresToken() throws Exception {
        mvc.perform(get("/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(code("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.instance").value("/me"));

        String token = login("9800000003");
        mvc.perform(get("/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+919800000003"));
    }

    @Test
    void logoutEverywhereRevokesExistingTokens() throws Exception {
        String token = login("9800000004");

        mvc.perform(post("/auth/logout-all").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(code("INVALID_TOKEN"));

        String fresh = login("9800000004");
        mvc.perform(get("/me").header("Authorization", bearer(fresh)))
                .andExpect(status().isOk());
    }

    @Test
    void healthStaysPublic() throws Exception {
        mvc.perform(get("/health")).andExpect(status().isOk());
    }

    // ---------- projects and roles ----------

    @Test
    void ownerManagesMembersAndRolesAreEnforced() throws Exception {
        String owner = login("9811111111");
        String contractor = login("9822222222");
        String stranger = login("9833333333");

        long projectId = createProject(owner, "Sharma house");

        // Owner adds the contractor by phone
        String added = mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9822222222\",\"name\":\"Ramesh\",\"role\":\"CONTRACTOR\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CONTRACTOR"))
                .andReturn().getResponse().getContentAsString();
        long contractorMemberId = ((Number) JsonPath.read(added, "$.memberId")).longValue();

        // Adding the same person again is a conflict
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9822222222\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isConflict())
                .andExpect(code("ALREADY_MEMBER"));

        // Contractor sees the project and its members
        mvc.perform(get("/projects").header("Authorization", bearer(contractor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].myRole").value("CONTRACTOR"));
        mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(contractor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // Contractor lacks MANAGE_MEMBERS: 403
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9844444444\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));

        // Non-member gets 404, not 403
        mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(code("PROJECT_NOT_FOUND"));

        // The only owner cannot remove themselves
        String ownerMembers = mvc.perform(get("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString();
        // Members are listed oldest first, so the creator (owner) is first
        long ownerMemberId = ((Number) JsonPath.read(ownerMembers, "$[0].memberId")).longValue();
        mvc.perform(delete("/projects/{id}/members/{memberId}", projectId, ownerMemberId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict())
                .andExpect(code("LAST_OWNER"));

        // Owner removes the contractor, who then loses access
        mvc.perform(delete("/projects/{id}/members/{memberId}", projectId, contractorMemberId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(contractor)))
                .andExpect(status().isNotFound());

        // Removed member can be added back with a new role
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9822222222\",\"role\":\"SUPERVISOR\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("SUPERVISOR"));
    }

    @Test
    void createProjectValidatesName() throws Exception {
        String owner = login("9855555555");
        mvc.perform(post("/projects").header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"projectType\":\"NEW_BUILD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("name must not be blank"));
    }

    // ---------- validation ----------

    @Test
    void otpMustBeDigits() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000005", "12ab", null)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("otp must be 4 to 8 digits"));
    }

    @Test
    void addMemberRequiresRoleAndValidPath() throws Exception {
        String owner = login("9877777777");
        long projectId = createProject(owner, "Gupta house");

        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9888888888\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("role must not be null"));

        mvc.perform(get("/projects/{id}/members", 0).header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("projectId must be greater than 0"));

        mvc.perform(get("/projects/{id}/members", "abc").header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("projectId has an invalid value"));
    }

    // ---------- config is read live from the table ----------

    @Test
    void configChangesApplyWithoutRestart() throws Exception {
        jdbc.update("UPDATE app_config SET config_value = '654321' WHERE config_key = 'auth.dummy-otp'");
        try {
            sendOtp("9899999999", "SIGNUP").andExpect(status().isOk());
            mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("9899999999", DUMMY_OTP, "Chetan")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(code("INVALID_OTP"));
            mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("9899999999", "654321", "Chetan")))
                    .andExpect(status().isOk());
        } finally {
            jdbc.update("UPDATE app_config SET config_value = '123456' WHERE config_key = 'auth.dummy-otp'");
        }
    }

    // ---------- error responses for framework-level errors ----------

    @Test
    void malformedJsonGivesMalformedRequest() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(code("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.MALFORMED_REQUEST.message()));
    }

    @Test
    void wrongMethodAndUnknownEndpointUseErrorCodes() throws Exception {
        mvc.perform(get("/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(code("METHOD_NOT_ALLOWED"));

        mvc.perform(post("/auth/login").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(code("UNSUPPORTED_MEDIA_TYPE"));

        String token = login("9800000006");
        mvc.perform(get("/no-such-endpoint").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(code("ENDPOINT_NOT_FOUND"));
    }

    @Test
    void garbageTokenGivesInvalidToken() throws Exception {
        mvc.perform(get("/me").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(code("INVALID_TOKEN"));
    }
}
