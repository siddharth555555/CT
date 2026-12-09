package com.ct;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Project details (F01): main fields as columns, display-only attributes from config, owner-only edits.
 * Phone numbers here start with 96.
 */
class ProjectDetailsIntegrationTest extends ApiTestSupport {

    private static final String FULL_PROJECT = """
            {"name":"Mehra flat","projectType":"RENOVATION","contractType":"TURNKEY","budget":1500000,
             "startDate":"2027-01-10","targetEndDate":"2027-04-30",
             "attributes":{"city":"Gurgaon","SOCIETY_NAME":"DLF Park","NOTES":"  "}}""";

    @Test
    void ownerCreatesReadsAndReplacesDetails() throws Exception {
        String owner = login("9600000001");
        String viewer = login("9600000002");

        String body = createWith(owner, FULL_PROJECT)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.myRole").value("OWNER"))
                .andExpect(jsonPath("$.projectType").value("RENOVATION"))
                .andExpect(jsonPath("$.contractType").value("TURNKEY"))
                .andExpect(jsonPath("$.status").value("PLANNING"))
                .andExpect(jsonPath("$.startDate").value("2027-01-10"))
                .andExpect(jsonPath("$.attributes.CITY").value("Gurgaon"))
                .andExpect(jsonPath("$.attributes.NOTES").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long projectId = ((Number) JsonPath.read(body, "$.id")).longValue();

        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budget").value(1500000))
                .andExpect(jsonPath("$.attributes.SOCIETY_NAME").value("DLF Park"));
        mvc.perform(get("/projects").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].projectType").value("RENOVATION"))
                .andExpect(jsonPath("$[0].status").value("PLANNING"));

        // A viewer can read the details but not edit them
        addMember(owner, projectId, "9600000002", "VIEWER");
        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("VIEWER"));
        replace(viewer, projectId, "{\"name\":\"X\",\"projectType\":\"NEW_BUILD\"}")
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));

        // PUT replaces everything: omitted fields are cleared, null status is kept
        replace(owner, projectId, "{\"name\":\"Mehra flat 2\",\"projectType\":\"RENOVATION\","
                + "\"attributes\":{\"CITY\":\"Noida\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mehra flat 2"))
                .andExpect(jsonPath("$.status").value("PLANNING"))
                .andExpect(jsonPath("$.budget").doesNotExist())
                .andExpect(jsonPath("$.attributes.CITY").value("Noida"))
                .andExpect(jsonPath("$.attributes.SOCIETY_NAME").doesNotExist());
        // Status leaves PLANNING only through Start
        replace(owner, projectId, "{\"name\":\"Mehra flat 2\",\"projectType\":\"RENOVATION\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict())
                .andExpect(code("INVALID_STATUS_CHANGE"));
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        replace(owner, projectId, "{\"name\":\"Mehra flat 2\",\"projectType\":\"RENOVATION\",\"status\":\"ON_HOLD\"}")
                .andExpect(jsonPath("$.status").value("ON_HOLD"));
    }

    @Test
    void detailsAreValidated() throws Exception {
        String owner = login("9600000011");

        createWith(owner, "{\"name\":\"A\",\"projectType\":\"NEW_BUILD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("FLOORS_REQUIRED"));

        createWith(owner, "{\"name\":\"A\",\"projectType\":\"NEW_BUILD\",\"floors\":1,\"attributes\":{\"COLOUR\":\"red\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_PROJECT_ATTRIBUTE"));

        createWith(owner, "{\"name\":\"A\",\"projectType\":\"NEW_BUILD\",\"floors\":1,"
                + "\"startDate\":\"2027-05-01\",\"targetEndDate\":\"2027-04-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_DATE_RANGE"));

        createWith(owner, "{\"name\":\"A\",\"projectType\":\"NEW_BUILD\",\"floors\":1,\"budget\":-5}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));

        createWith(owner, "{\"name\":\"A\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("projectType must not be null"));
    }

    @Test
    void supplierCannotSeeProjectDetails() throws Exception {
        String owner = login("9600000021");
        long projectId = createProject(owner, "Rao house");
        addSupplier(owner, projectId, "{\"phone\":\"9600000022\",\"items\":[\"SAND\"]}")
                .andExpect(status().isOk());
        String supplier = login("9600000022");

        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(supplier)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/projects").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$[0].myRole").value("SUPPLIER"))
                .andExpect(jsonPath("$[0].projectType").doesNotExist());
    }

    private ResultActions createWith(String token, String json) throws Exception {
        return mvc.perform(post("/projects").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions replace(String token, long projectId, String json) throws Exception {
        return mvc.perform(put("/projects/{id}", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}
