package com.ct;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end checks of login, tokens, validation, project roles and config-driven permissions,
 * against an in-memory database built by the real Flyway migrations.
 * Each test uses its own phone numbers because the database is shared.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthAndAccessIntegrationTest {

    private static final String DUMMY_OTP = "123456";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    // ---------- login and tokens ----------

    @Test
    void loginWithDummyOtpCreatesUserAndReturnsToken() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000001", DUMMY_OTP, "Asha")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.phone").value("+919800000001"))
                .andExpect(jsonPath("$.user.name").value("Asha"));
    }

    @Test
    void wrongOtpIsRejected() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000002", "000000", null)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidPhoneIsRejected() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("12345", DUMMY_OTP, null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void meRequiresToken() throws Exception {
        mvc.perform(get("/me")).andExpect(status().isUnauthorized());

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
                .andExpect(status().isUnauthorized());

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
                        .content("{\"phone\":\"9822222222\",\"role\":\"DEALER\"}"))
                .andExpect(status().isConflict());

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
                        .content("{\"phone\":\"9844444444\",\"role\":\"DEALER\"}"))
                .andExpect(status().isForbidden());

        // Non-member gets 404, not 403
        mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());

        // The only owner cannot remove themselves
        String ownerMembers = mvc.perform(get("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString();
        // Members are listed oldest first, so the creator (owner) is first
        long ownerMemberId = ((Number) JsonPath.read(ownerMembers, "$[0].memberId")).longValue();
        mvc.perform(delete("/projects/{id}/members/{memberId}", projectId, ownerMemberId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());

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
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- validation ----------

    @Test
    void otpMustBeDigits() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("9800000005", "12ab", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("otp must be 4 to 8 digits"));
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
                .andExpect(jsonPath("$.detail").value("role must not be null"));

        mvc.perform(get("/projects/{id}/members", 0).header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("projectId must be greater than 0"));
    }

    // ---------- config is read live from the table ----------

    @Test
    void configChangesApplyWithoutRestart() throws Exception {
        jdbc.update("UPDATE app_config SET config_value = '654321' WHERE config_key = 'auth.dummy-otp'");
        try {
            mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("9899999999", "654321", null)))
                    .andExpect(status().isOk());
            mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("9899999999", DUMMY_OTP, null)))
                    .andExpect(status().isUnauthorized());
        } finally {
            jdbc.update("UPDATE app_config SET config_value = '123456' WHERE config_key = 'auth.dummy-otp'");
        }
    }

    // ---------- helpers ----------

    private String login(String phone) throws Exception {
        String body = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(phone, DUMMY_OTP, null)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private long createProject(String token, String name) throws Exception {
        ResultActions result = mvc.perform(post("/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.myRole").value("OWNER"));
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static String loginJson(String phone, String otp, String name) {
        return name == null
                ? "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\"}"
                : "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\",\"name\":\"" + name + "\"}";
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
