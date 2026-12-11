package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The owner or site lead fits a site's stage plan to the job: add, edit, skip, restore and reorder.
 * Phone numbers here start with 951.
 */
class StagePlanEditIntegrationTest extends ApiTestSupport {

    /** NEW_BUILD with one floor. */
    private static final int PLAN_SIZE = 22;

    @Test
    void ownerAddsSkipsRestoresAndMovesStages() throws Exception {
        String owner = login("9510000001");
        String engineer = login("9510000002");
        long projectId = createProject(owner, "Rao house");
        addMember(owner, projectId, "9510000002", "ENGINEER");
        String plan = stages(owner, projectId).andReturn().getResponse().getContentAsString();
        long soilTest = idAt(plan, "$[0].id");
        long design = idAt(plan, "$[1].id");
        long sitePrep = idAt(plan, "$[6].id");
        long snag = idAt(plan, "$[20].id");
        long handover = idAt(plan, "$[21].id");

        // Add a stage of the site's own after site preparation; it takes that stage's phase
        long borewell = idAt(add(owner, projectId, stageJson("Borewell", "CONTRACTOR", null, 0, sitePrep))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stageCode").value("CUSTOM_1"))
                .andExpect(jsonPath("$.name").value("Borewell"))
                .andExpect(jsonPath("$.phase").value("STRUCTURE"))
                .andExpect(jsonPath("$.seq").value(8))
                .andExpect(jsonPath("$.status").value("NOT_STARTED"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        stages(owner, projectId)
                .andExpect(jsonPath("$", hasSize(PLAN_SIZE + 1)))
                .andExpect(jsonPath("$[7].id").value(borewell))
                .andExpect(jsonPath("$[8].stageCode").value("EXCAVATION"));

        // Nothing goes after handover; viewers and suppliers can't own a stage; fields are checked
        add(owner, projectId, stageJson("Party", "OWNER", null, 0, handover))
                .andExpect(status().isConflict()).andExpect(code("STAGE_AFTER_HANDOVER"));
        add(owner, projectId, stageJson("Gate", "SUPPLIER", null, 0, sitePrep))
                .andExpect(status().isBadRequest()).andExpect(code("INVALID_STAGE_ROLE"));
        add(owner, projectId, stageJson("Gate", "CONTRACTOR", "VIEWER", 0, sitePrep))
                .andExpect(code("INVALID_STAGE_ROLE"));
        add(owner, projectId, stageJson(" ", "CONTRACTOR", null, 99, sitePrep))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItems("name must not be blank",
                        "waitDays must be less than or equal to 60")));
        add(owner, projectId, stageJson("Gate", "CONTRACTOR", null, 0, 999_999L))
                .andExpect(status().isNotFound()).andExpect(code("STAGE_NOT_FOUND"));
        // Only the owner or the site lead changes the plan
        add(engineer, projectId, stageJson("Gate", "CONTRACTOR", null, 0, sitePrep))
                .andExpect(status().isForbidden());
        skip(engineer, projectId, soilTest).andExpect(status().isForbidden());

        // Skip: kept but marked, and a floor change neither brings it back nor loses the added stage
        skip(owner, projectId, soilTest).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SKIPPED"));
        skip(owner, projectId, soilTest).andExpect(code("STAGE_HAS_PROGRESS"));
        skip(owner, projectId, handover).andExpect(status().isConflict()).andExpect(code("INVALID_STAGE_STATE"));
        updateStage(owner, projectId, soilTest, "IN_PROGRESS").andExpect(code("INVALID_STAGE_STATE"));
        updateStage(owner, projectId, design, "SKIPPED").andExpect(code("INVALID_STAGE_STATE"));
        replaceDetails(owner, projectId, 2).andExpect(status().isOk());
        stages(owner, projectId)
                .andExpect(jsonPath("$", hasSize(PLAN_SIZE + 1 + 3)))
                .andExpect(jsonPath("$[0].status").value("SKIPPED"))
                .andExpect(jsonPath("$[7].id").value(borewell))
                .andExpect(jsonPath("$[13].stageCode").value("COLUMNS"))
                .andExpect(jsonPath("$[13].floor").value(1))
                .andExpect(jsonPath("$[" + (PLAN_SIZE + 3) + "].stageCode").value("HANDOVER"));
        replaceDetails(owner, projectId, 1).andExpect(status().isOk());
        restore(owner, projectId, soilTest).andExpect(jsonPath("$.status").value("NOT_STARTED"));
        restore(owner, projectId, soilTest).andExpect(code("INVALID_STAGE_STATE"));

        // Move: swaps with the next stage that isn't skipped; handover stays last
        move(owner, projectId, borewell, "up").andExpect(jsonPath("$.seq").value(7));
        stages(owner, projectId).andExpect(jsonPath("$[6].id").value(borewell))
                .andExpect(jsonPath("$[7].id").value(sitePrep));
        move(owner, projectId, snag, "down").andExpect(code("STAGE_AFTER_HANDOVER"));
        move(owner, projectId, handover, "up").andExpect(code("STAGE_AFTER_HANDOVER"));
        move(owner, projectId, soilTest, "up").andExpect(jsonPath("$.seq").value(1));

        // Every change is in the history
        mvc.perform(get("/projects/{id}/history?target=STAGE", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[*].action", hasItems("ADDED", "SKIPPED", "RESTORED", "MOVED")));
    }

    @Test
    void editKeepsDoneStagesAndGatesHonest() throws Exception {
        String owner = login("9510000011");
        String contractor = login("9510000012");
        login("9510000013");
        long projectId = createProject(owner, "Iyer house");
        long contractorId = idAt(addMember(owner, projectId, "9510000012", "CONTRACTOR"), "$.userId");
        addMember(owner, projectId, "9510000013", "ENGINEER");
        String engineer = login("9510000013");
        String plan = stages(owner, projectId).andReturn().getResponse().getContentAsString();
        long sitePrep = idAt(plan, "$[6].id");
        long excavation = idAt(plan, "$[7].id");
        long foundation = idAt(plan, "$[8].id");
        long plinth = idAt(plan, "$[9].id");
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());

        // Rename and change the gates of a stage that hasn't finished
        edit(owner, projectId, plinth, stageJson("Plinth beam", "CONTRACTOR", null, 3, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Plinth beam"))
                .andExpect(jsonPath("$.stageCode").value("PLINTH_BEAM_BACKFILL"))
                .andExpect(jsonPath("$.signoffRole").doesNotExist())
                .andExpect(jsonPath("$.waitDays").value(3));
        edit(owner, projectId, plinth, stageJson("Plinth beam", "VIEWER", null, 3, null))
                .andExpect(code("INVALID_STAGE_ROLE"));

        // A new sign-off role clears a sign-off the old role gave
        updateStage(contractor, projectId, foundation, "IN_PROGRESS").andExpect(status().isOk());
        mvc.perform(post("/projects/{id}/stages/{sid}/sign-off", projectId, foundation)
                        .header("Authorization", bearer(engineer)))
                .andExpect(jsonPath("$.signedOffAt").exists());
        edit(owner, projectId, foundation, stageJson("Foundation", "CONTRACTOR", "SUPERVISOR", 0, null))
                .andExpect(jsonPath("$.signoffRole").value("SUPERVISOR"))
                .andExpect(jsonPath("$.signedOffAt").doesNotExist());

        // A started stage can't be skipped; a DONE stage only takes a new name
        skip(owner, projectId, foundation).andExpect(code("STAGE_HAS_PROGRESS"));
        updateStage(contractor, projectId, sitePrep, "DONE").andExpect(status().isOk());
        edit(owner, projectId, sitePrep, stageJson("Clearing", "ENGINEER", null, 0, null))
                .andExpect(code("INVALID_STAGE_STATE"));
        edit(owner, projectId, sitePrep, stageJson("Clearing", "CONTRACTOR", null, 0, null))
                .andExpect(jsonPath("$.name").value("Clearing"));

        // A live payment term holds its stage; a skipped stage can't take a payment term
        long pay = idAt(mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Dig\",\"amount\":5000,\"payeeUserId\":" + contractorId
                                + ",\"stageId\":" + excavation + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stageName").doesNotExist())
                .andReturn().getResponse().getContentAsString(), "$.id");
        skip(owner, projectId, excavation).andExpect(code("STAGE_HAS_PAYMENT"));
        mvc.perform(post("/projects/{id}/milestones/{mid}/withdraw", projectId, pay)
                .header("Authorization", bearer(owner))).andExpect(status().isOk());
        skip(owner, projectId, excavation).andExpect(jsonPath("$.status").value("SKIPPED"));
        mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Dig\",\"amount\":5000,\"payeeUserId\":" + contractorId
                                + ",\"stageId\":" + excavation + "}"))
                .andExpect(code("INVALID_STAGE_STATE"));

        mvc.perform(get("/projects/{id}/history?target=STAGE", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[*].detail", hasItems(
                        "PLINTH_BEAM_BACKFILL: name - -> Plinth beam; sign-off ENGINEER -> -; wait days 0 -> 3")));
    }

    @Test
    void siteLeadEditsThePlanOthersCannot() throws Exception {
        String contractor = login("9510000021");
        String stranger = login("9510000022");
        String helper = login("9510000023");
        long projectId = idAt(mvc.perform(post("/projects").header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Lead site\",\"projectType\":\"NEW_BUILD\",\"floors\":1,"
                                + "\"contractType\":\"LABOUR_ONLY\",\"myRole\":\"CONTRACTOR\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        addMember(contractor, projectId, "9510000023", "CONTRACTOR");
        long first = idAt(stages(contractor, projectId).andReturn().getResponse().getContentAsString(), "$[0].id");

        add(contractor, projectId, stageJson("Boundary wall", "CONTRACTOR", null, 0, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seq").value(1))
                .andExpect(jsonPath("$.phase").value("PLANNING"));
        skip(contractor, projectId, first).andExpect(status().isOk());
        // A contractor who isn't the site lead can't; a non-member gets 404; no token gets 401
        add(helper, projectId, stageJson("X", "CONTRACTOR", null, 0, null)).andExpect(status().isForbidden());
        skip(stranger, projectId, first).andExpect(status().isNotFound());
        mvc.perform(delete("/projects/{id}/stages/{sid}", projectId, first)).andExpect(status().isUnauthorized());
    }

    private static String stageJson(String name, String role, String signoffRole, int waitDays, Long afterStageId) {
        return "{\"name\":\"" + name + "\",\"role\":\"" + role + "\""
                + (signoffRole == null ? "" : ",\"signoffRole\":\"" + signoffRole + "\"")
                + ",\"waitDays\":" + waitDays
                + (afterStageId == null ? "" : ",\"afterStageId\":" + afterStageId) + "}";
    }

    private ResultActions stages(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(token)));
    }

    private ResultActions add(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/stages", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions edit(String token, long projectId, long stageId, String json) throws Exception {
        return mvc.perform(put("/projects/{id}/stages/{sid}/details", projectId, stageId)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions skip(String token, long projectId, long stageId) throws Exception {
        return mvc.perform(delete("/projects/{id}/stages/{sid}", projectId, stageId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions restore(String token, long projectId, long stageId) throws Exception {
        return mvc.perform(post("/projects/{id}/stages/{sid}/restore", projectId, stageId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions move(String token, long projectId, long stageId, String way) throws Exception {
        return mvc.perform(post("/projects/{id}/stages/{sid}/move-" + way, projectId, stageId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions updateStage(String token, long projectId, long stageId, String status) throws Exception {
        return mvc.perform(put("/projects/{id}/stages/{sid}", projectId, stageId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }

    private ResultActions replaceDetails(String token, long projectId, int floors) throws Exception {
        return mvc.perform(put("/projects/{id}", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Rao house\",\"projectType\":\"NEW_BUILD\",\"floors\":" + floors + "}"));
    }
}
