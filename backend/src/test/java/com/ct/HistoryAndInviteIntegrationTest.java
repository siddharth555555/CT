package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The project history (F05) and invited vs joined people (F02). Phone numbers here start with 902. */
class HistoryAndInviteIntegrationTest extends ApiTestSupport {

    @Test
    void everyChangeIsInTheHistoryForTheOwnerOnly() throws Exception {
        String owner = login("9020000001");
        String contractor = login("9020000002");
        String outsider = login("9020000009");
        long projectId = createProject(owner, "Dutta house");
        long memberId = idAt(addMember(owner, projectId, "9020000002", "CONTRACTOR"), "$.memberId");
        mvc.perform(put("/projects/{id}", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dutta villa\",\"projectType\":\"NEW_BUILD\",\"floors\":1,\"budget\":5000000}"))
                .andExpect(status().isOk());
        mvc.perform(delete("/projects/{id}/members/{mid}", projectId, memberId).header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());

        history(owner, projectId, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[0].target").value("MEMBER"))
                .andExpect(jsonPath("$.items[0].action").value("REMOVED"))
                .andExpect(jsonPath("$.items[1].target").value("PROJECT"))
                .andExpect(jsonPath("$.items[1].action").value("UPDATED"))
                .andExpect(jsonPath("$.items[1].detail").value("name Dutta house -> Dutta villa; budget - -> 5000000"))
                .andExpect(jsonPath("$.items[1].byUserId").isNumber())
                .andExpect(jsonPath("$.items[1].byName").value("User 0001"))
                .andExpect(jsonPath("$.items[1].at").isNotEmpty())
                .andExpect(jsonPath("$.items[2].action").value("ADDED"))
                .andExpect(jsonPath("$.items[2].detail").value("User 0002 +919020000002 as CONTRACTOR"))
                .andExpect(jsonPath("$.items[3].action").value("CREATED"));

        // Filters: kind of record, one record, search, oldest first, paging
        history(owner, projectId, "?target=MEMBER").andExpect(jsonPath("$.total").value(2));
        history(owner, projectId, "?target=MEMBER&targetId=" + memberId).andExpect(jsonPath("$.total").value(2));
        history(owner, projectId, "?q=villa").andExpect(jsonPath("$.items", hasSize(1)));
        history(owner, projectId, "?sort=oldest&size=1")
                .andExpect(jsonPath("$.items[0].action").value("CREATED"))
                .andExpect(jsonPath("$.total").value(4));
        history(owner, projectId, "?from=2027-02-01&to=2027-01-01").andExpect(code("INVALID_DATE_RANGE"));
        history(owner, projectId, "?target=NOPE").andExpect(status().isBadRequest());
        history(owner, projectId, "?size=500").andExpect(code("VALIDATION_FAILED"));

        // Owner only; not on the project = 404
        addMember(owner, projectId, "9020000002", "CONTRACTOR");
        history(contractor, projectId, "").andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        history(outsider, projectId, "").andExpect(status().isNotFound()).andExpect(code("PROJECT_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/history", projectId)).andExpect(status().isUnauthorized());
    }

    @Test
    void peopleShowAsInvitedUntilTheyLogIn() throws Exception {
        String owner = login("9020000011");
        long projectId = createProject(owner, "Ghosh house");
        addMember(owner, projectId, "9020000012", "ENGINEER");
        addSupplier(owner, projectId, "{\"phone\":\"9020000013\",\"items\":[\"STEEL\"]}")
                .andExpect(jsonPath("$.joined").value(false));

        members(owner, projectId)
                .andExpect(jsonPath("$[0].joined").value(true))
                .andExpect(jsonPath("$[1].phone").value("+919020000012"))
                .andExpect(jsonPath("$[1].joined").value(false));
        suppliers(owner, projectId).andExpect(jsonPath("$[0].joined").value(false));

        // Logging in once is joining
        login("9020000012");
        login("9020000013");
        members(owner, projectId).andExpect(jsonPath("$[1].joined").value(true));
        suppliers(owner, projectId).andExpect(jsonPath("$[0].joined").value(true));
        history(owner, projectId, "?target=SUPPLIER")
                .andExpect(jsonPath("$.items[0].detail").value(containsString("STEEL")));
    }

    private ResultActions history(String token, long projectId, String query) throws Exception {
        return mvc.perform(get("/projects/{id}/history" + query, projectId).header("Authorization", bearer(token)));
    }

    private ResultActions members(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(token)));
    }

    private ResultActions suppliers(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/suppliers", projectId).header("Authorization", bearer(token)));
    }
}
