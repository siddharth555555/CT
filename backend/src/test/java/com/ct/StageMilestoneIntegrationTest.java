package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Project start, stage tracker (F13) and payment milestones (F12). Phone numbers here start with 95.
 */
class StageMilestoneIntegrationTest extends ApiTestSupport {

    @Test
    void startCreatesStagesAndOnlyActiveProjectsMoveForward() throws Exception {
        String owner = login("9500000001");
        String contractor = login("9500000002");
        String supervisor = login("9500000003");
        long projectId = createProject(owner, "Kumar house");
        addMember(owner, projectId, "9500000002", "CONTRACTOR");
        addMember(owner, projectId, "9500000003", "SUPERVISOR");

        // Milestones can be set up before the start, but not requested
        long milestoneId = idAt(createMilestone(owner, projectId, "{\"title\":\"Footing done\",\"amount\":150000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/projects/{id}/milestones/{mid}/request", projectId, milestoneId)
                        .header("Authorization", bearer(contractor)))
                .andExpect(status().isConflict())
                .andExpect(code("PROJECT_NOT_ACTIVE"));
        mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(0)));

        // Anyone working on the project can start it, once
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(supervisor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startDate").isNotEmpty());
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isConflict())
                .andExpect(code("PROJECT_ALREADY_STARTED"));

        // Stages come from the NEW_BUILD template
        String stages = mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].stageCode").value("EXCAVATION_FOUNDATION"))
                .andExpect(jsonPath("$[0].status").value("NOT_STARTED"))
                .andReturn().getResponse().getContentAsString();
        long firstStage = idAt(stages, "$[0].id");

        updateStage(contractor, projectId, firstStage, "IN_PROGRESS")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startedOn").isNotEmpty())
                .andExpect(jsonPath("$.completedOn").doesNotExist());
        updateStage(contractor, projectId, firstStage, "DONE")
                .andExpect(jsonPath("$.completedOn").isNotEmpty());
        updateStage(supervisor, projectId, firstStage, "IN_PROGRESS")
                .andExpect(status().isForbidden());
        updateStage(owner, projectId, 999999L, "DONE")
                .andExpect(status().isNotFound())
                .andExpect(code("STAGE_NOT_FOUND"));
    }

    @Test
    void milestoneRequestApproveRejectFlow() throws Exception {
        String owner = login("9500000011");
        String contractor = login("9500000012");
        long projectId = createProject(owner, "Joshi house");
        addMember(owner, projectId, "9500000012", "CONTRACTOR");
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        long stageId = idAt(mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString(), "$[1].id");

        createMilestone(contractor, projectId, "{\"title\":\"X\",\"amount\":1}")
                .andExpect(status().isForbidden());
        createMilestone(owner, projectId, "{\"title\":\"X\",\"amount\":1,\"stageId\":999999}")
                .andExpect(status().isNotFound())
                .andExpect(code("STAGE_NOT_FOUND"));
        createMilestone(owner, projectId, "{\"title\":\"X\",\"amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));

        long milestoneId = idAt(createMilestone(owner, projectId,
                        "{\"title\":\"Plinth beam cast\",\"amount\":200000,\"stageId\":" + stageId + "}")
                .andExpect(jsonPath("$.stageCode").value("PLINTH_COLUMNS"))
                .andReturn().getResponse().getContentAsString(), "$.id");

        milestoneAction(contractor, projectId, milestoneId, "request")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.requestedBy").isNumber());
        milestoneAction(contractor, projectId, milestoneId, "approve")
                .andExpect(status().isForbidden());

        mvc.perform(post("/projects/{id}/milestones/{mid}/reject", projectId, milestoneId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Curing not done\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionNote").value("Curing not done"));

        milestoneAction(contractor, projectId, milestoneId, "request")
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.decisionNote").doesNotExist());
        milestoneAction(owner, projectId, milestoneId, "approve")
                .andExpect(jsonPath("$.status").value("APPROVED"));
        milestoneAction(contractor, projectId, milestoneId, "request")
                .andExpect(status().isConflict())
                .andExpect(code("INVALID_MILESTONE_STATE"));

        mvc.perform(get("/projects/{id}/milestones", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void renovationUsesItsTemplateAndKeepsRecordedStartDate() throws Exception {
        String owner = login("9500000021");
        long projectId = idAt(mvc.perform(post("/projects").header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Flat 1204\",\"projectType\":\"RENOVATION\",\"startDate\":\"2027-02-01\"}"))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.startDate").value("2027-02-01"));
        mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].stageCode").value("DEMOLITION"));
    }

    private ResultActions createMilestone(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions milestoneAction(String token, long projectId, long milestoneId, String action)
            throws Exception {
        return mvc.perform(post("/projects/{id}/milestones/{mid}/" + action, projectId, milestoneId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions updateStage(String token, long projectId, long stageId, String status) throws Exception {
        return mvc.perform(put("/projects/{id}/stages/{sid}", projectId, stageId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\"}"));
    }
}
