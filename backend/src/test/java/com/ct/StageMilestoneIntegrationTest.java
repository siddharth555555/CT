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
 * Stage plan from templates (planning, per-floor structure, gates) and milestones agreed between the
 * owner and a service provider. Phone numbers here start with 95.
 */
class StageMilestoneIntegrationTest extends ApiTestSupport {

    /** 6 planning + 4 structure + 2 per floor (columns, slab) + 1 per floor (brickwork) + 7 finishing + 2 handover. */
    private static int stageCount(int floors) {
        return 6 + 4 + 2 * floors + floors + 7 + 2;
    }

    @Test
    void planIsBuiltOnCreateAndFollowsFloors() throws Exception {
        String owner = login("9500000001");
        String contractor = login("9500000002");
        long projectId = createWith(owner, "{\"name\":\"Kumar house\",\"projectType\":\"NEW_BUILD\",\"floors\":2}");
        addMember(owner, projectId, "9500000002", "CONTRACTOR");

        // Planning first, then structure interleaved by floor, brickwork per floor, then finishing
        String plan = stages(owner, projectId)
                .andExpect(jsonPath("$", hasSize(stageCount(2))))
                .andExpect(jsonPath("$[0].phase").value("PLANNING"))
                .andExpect(jsonPath("$[1].stageCode").value("ARCHITECTURAL_DESIGN"))
                .andExpect(jsonPath("$[1].role").value("ARCHITECT"))
                .andExpect(jsonPath("$[10].stageCode").value("COLUMNS"))
                .andExpect(jsonPath("$[10].floor").value(0))
                .andExpect(jsonPath("$[11].stageCode").value("SLAB"))
                .andExpect(jsonPath("$[11].waitDays").value(7))
                .andExpect(jsonPath("$[12].stageCode").value("COLUMNS"))
                .andExpect(jsonPath("$[12].floor").value(1))
                .andExpect(jsonPath("$[14].stageCode").value("BRICKWORK"))
                .andExpect(jsonPath("$[" + (stageCount(2) - 1) + "].stageCode").value("HANDOVER"))
                .andReturn().getResponse().getContentAsString();
        long columnsFloor1 = idAt(plan, "$[12].id");

        // Floors change: stages added or removed to match
        replaceDetails(owner, projectId, 3).andExpect(status().isOk());
        stages(owner, projectId).andExpect(jsonPath("$", hasSize(stageCount(3))));
        replaceDetails(owner, projectId, 2).andExpect(status().isOk());

        // ...but not if a stage that would go has started
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        updateStage(contractor, projectId, columnsFloor1, "IN_PROGRESS").andExpect(status().isOk());
        replaceDetails(owner, projectId, 1)
                .andExpect(status().isConflict())
                .andExpect(code("PLAN_CHANGE_BLOCKED"));
    }

    @Test
    void stageRolesPhasesAndGates() throws Exception {
        String owner = login("9500000011");
        String architect = login("9500000012");
        String contractor = login("9500000013");
        String engineer = login("9500000014");
        long projectId = createProject(owner, "Joshi house");
        addMember(owner, projectId, "9500000012", "ARCHITECT");
        addMember(owner, projectId, "9500000013", "CONTRACTOR");
        addMember(owner, projectId, "9500000014", "ENGINEER");
        String plan = stages(owner, projectId).andReturn().getResponse().getContentAsString();
        long design = idAt(plan, "$[1].id");
        long sitePrep = idAt(plan, "$[6].id");
        long foundation = idAt(plan, "$[8].id");
        long slab = idAt(plan, "$[11].id");

        // Planning stages move before Start, only by their own role or the owner
        updateStage(contractor, projectId, design, "IN_PROGRESS")
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        updateStage(architect, projectId, design, "IN_PROGRESS").andExpect(status().isOk());
        updateStage(architect, projectId, design, "DONE")
                .andExpect(status().isConflict())
                .andExpect(code("STAGE_SIGNOFF_REQUIRED"));
        signOff(engineer, projectId, design).andExpect(status().isForbidden());
        signOff(owner, projectId, design)
                .andExpect(jsonPath("$.signedOffBy").isNumber());
        updateStage(architect, projectId, design, "DONE")
                .andExpect(jsonPath("$.status").value("DONE"));

        // Site stages wait for Start
        updateStage(contractor, projectId, foundation, "IN_PROGRESS")
                .andExpect(status().isConflict())
                .andExpect(code("PROJECT_NOT_ACTIVE"));
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(engineer)))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Engineer signs off reinforcement before it's done
        updateStage(contractor, projectId, foundation, "IN_PROGRESS").andExpect(status().isOk());
        signOff(engineer, projectId, foundation).andExpect(status().isOk());
        updateStage(contractor, projectId, foundation, "DONE").andExpect(jsonPath("$.status").value("DONE"));

        // Slab also needs 7 curing days
        updateStage(contractor, projectId, slab, "IN_PROGRESS").andExpect(status().isOk());
        signOff(engineer, projectId, slab).andExpect(status().isOk());
        updateStage(contractor, projectId, slab, "DONE")
                .andExpect(status().isConflict())
                .andExpect(code("STAGE_WAIT_PENDING"));

        // Sign-off only where the stage needs one, and only while in progress
        signOff(owner, projectId, sitePrep).andExpect(code("INVALID_STAGE_STATE"));

        // Planned dates (owner)
        planStage(owner, projectId, sitePrep, "{\"plannedStart\":\"2027-05-10\",\"plannedEnd\":\"2027-05-01\"}")
                .andExpect(code("INVALID_DATE_RANGE"));
        planStage(owner, projectId, sitePrep, "{\"plannedStart\":\"2027-05-01\",\"plannedEnd\":\"2027-05-10\"}")
                .andExpect(jsonPath("$.plannedEnd").value("2027-05-10"));
        planStage(contractor, projectId, sitePrep, "{}").andExpect(status().isForbidden());
    }

    @Test
    void milestonesAreAgreedBetweenOwnerAndPayee() throws Exception {
        String owner = login("9500000021");
        String contractor = login("9500000022");
        String architect = login("9500000023");
        long projectId = createProject(owner, "Rao house");
        long ownerId = idAt(mvc.perform(get("/me").header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString(), "$.id");
        long contractorId = idAt(addMember(owner, projectId, "9500000022", "CONTRACTOR"), "$.userId");
        long architectId = idAt(addMember(owner, projectId, "9500000023", "ARCHITECT"), "$.userId");
        long foundation = idAt(stages(owner, projectId).andReturn().getResponse().getContentAsString(), "$[8].id");

        // Payee must be a non-owner member; only owner or payee may propose
        propose(owner, projectId, "{\"title\":\"X\",\"amount\":1,\"payeeUserId\":" + ownerId + "}")
                .andExpect(code("INVALID_PAYEE"));
        propose(architect, projectId, "{\"title\":\"X\",\"amount\":1,\"payeeUserId\":" + contractorId + "}")
                .andExpect(status().isForbidden());

        // Owner proposes contractor terms; only the contractor can accept
        long foundationPay = idAt(propose(owner, projectId, "{\"title\":\"Foundation done\",\"amount\":200000,"
                        + "\"payeeUserId\":" + contractorId + ",\"stageId\":" + foundation + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.stageCode").value("FOUNDATION"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        action(owner, projectId, foundationPay, "accept").andExpect(status().isForbidden());
        action(architect, projectId, foundationPay, "accept").andExpect(status().isForbidden());
        action(contractor, projectId, foundationPay, "accept")
                .andExpect(jsonPath("$.status").value("AGREED"))
                .andExpect(jsonPath("$.agreedBy").value(contractorId));
        action(contractor, projectId, foundationPay, "request")
                .andExpect(status().isConflict())
                .andExpect(code("STAGE_NOT_DONE"));
        mvc.perform(get("/projects/{id}/history?target=MILESTONE&targetId=" + foundationPay, projectId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].action").value("ACCEPTED"))
                .andExpect(jsonPath("$.items[0].byUserId").value(contractorId))
                .andExpect(jsonPath("$.items[1].detail").value("Foundation done, amount 200000, round 1"));

        // Architect proposes their fee; owner sends back a lower amount; architect meets halfway; owner accepts
        long fee = idAt(propose(architect, projectId, "{\"title\":\"Design fee\",\"amount\":50000,"
                        + "\"payeeUserId\":" + architectId + ",\"terms\":\"Drawings and approvals\"}")
                .andExpect(jsonPath("$.roundNo").value(1))
                .andReturn().getResponse().getContentAsString(), "$.id");
        action(contractor, projectId, fee, "accept").andExpect(status().isForbidden());
        counter(architect, projectId, fee, "{\"title\":\"Design fee\",\"amount\":48000,\"payeeUserId\":" + architectId + "}")
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        counter(owner, projectId, fee, "{\"title\":\"Design fee\",\"amount\":40000,\"payeeUserId\":" + architectId
                + ",\"terms\":\"Drawings, approvals and 2 site visits\",\"note\":\"Add site visits\"}")
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.roundNo").value(2))
                .andExpect(jsonPath("$.proposedBy").value(ownerId));
        action(owner, projectId, fee, "accept").andExpect(status().isForbidden());
        counter(architect, projectId, fee, "{\"title\":\"Design fee\",\"amount\":45000,\"payeeUserId\":" + ownerId + "}")
                .andExpect(code("INVALID_PAYEE"));
        counter(architect, projectId, fee, "{\"title\":\"Design fee\",\"amount\":45000,\"payeeUserId\":" + architectId
                + ",\"terms\":\"Drawings, approvals and 2 site visits\"}")
                .andExpect(jsonPath("$.roundNo").value(3))
                .andExpect(jsonPath("$.amount").value(45000));
        mvc.perform(get("/projects/{id}/milestones", projectId).param("waiting", "true")
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(fee));
        action(owner, projectId, fee, "accept").andExpect(jsonPath("$.status").value("AGREED"));
        mvc.perform(get("/projects/{id}/milestones/{mid}", projectId, fee).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.roundNo").value(3))
                .andExpect(jsonPath("$.agreedBy").value(ownerId));
        mvc.perform(get("/projects/{id}/milestones/{mid}", projectId, 999999).header("Authorization", bearer(owner)))
                .andExpect(code("MILESTONE_NOT_FOUND"));
        counter(architect, projectId, fee, "{\"title\":\"Design fee\",\"amount\":1,\"payeeUserId\":" + architectId + "}")
                .andExpect(code("ACCESS_DENIED"));
        mvc.perform(get("/projects/{id}/milestones/{mid}/rounds", projectId, fee).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].amount").value(50000))
                .andExpect(jsonPath("$[1].note").value("Add site visits"))
                .andExpect(jsonPath("$[1].proposedBy").value(ownerId))
                .andExpect(jsonPath("$[2].proposedBy").value(architectId));

        // Only the payee requests; owner approves (works before Start for planning fees)
        action(contractor, projectId, fee, "request").andExpect(status().isForbidden());
        action(architect, projectId, fee, "request").andExpect(jsonPath("$.status").value("REQUESTED"));
        action(owner, projectId, fee, "approve").andExpect(jsonPath("$.status").value("APPROVED"));

        // Terms are locked once money moved
        mvc.perform(post("/projects/{id}/payments", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"milestoneId\":" + foundationPay + ",\"amount\":10000,\"mode\":\"UPI\",\"kind\":\"ADVANCE\"}"))
                .andExpect(status().isCreated());
        counter(contractor, projectId, foundationPay, "{\"title\":\"Foundation\",\"amount\":1,\"payeeUserId\":" + contractorId + "}")
                .andExpect(code("INVALID_MILESTONE_STATE"));

        mvc.perform(get("/projects/{id}/milestones", projectId).param("sort", "oldest")
                        .header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].money.paid").value(10000))
                .andExpect(jsonPath("$.items[0].money.status").value("ADVANCE_PAID"));
        mvc.perform(get("/projects/{id}/milestones", projectId).param("q", "design").param("status", "APPROVED,AGREED")
                        .header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].terms").value("Drawings, approvals and 2 site visits"));

        // A proposal can be withdrawn by its sender, only while it waits for an answer
        long extra = idAt(propose(contractor, projectId, "{\"title\":\"Extra\",\"amount\":5000,\"payeeUserId\":" + contractorId + "}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        action(owner, projectId, extra, "withdraw").andExpect(status().isForbidden());
        action(contractor, projectId, extra, "withdraw").andExpect(jsonPath("$.status").value("WITHDRAWN"));
        action(owner, projectId, extra, "accept").andExpect(code("INVALID_MILESTONE_STATE"));
    }

    @Test
    void renovationUsesItsTemplateAndStartKeepsRecordedDate() throws Exception {
        String owner = login("9500000031");
        long projectId = createWith(owner,
                "{\"name\":\"Flat 1204\",\"projectType\":\"RENOVATION\",\"startDate\":\"2027-02-01\"}");

        stages(owner, projectId)
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].stageCode").value("DEMOLITION"));
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.startDate").value("2027-02-01"));
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(code("PROJECT_ALREADY_STARTED"));
    }

    @Test
    void handoverDoneCompletesTheSite() throws Exception {
        String owner = login("9500000041");
        long projectId = createWith(owner, "{\"name\":\"Flat 801\",\"projectType\":\"RENOVATION\"}");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9500000042\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)));
        String plan = stages(owner, projectId).andReturn().getResponse().getContentAsString();
        long painting = idAt(plan, "$[4].id");
        long handover = idAt(plan, "$[5].id");

        // Any other stage done keeps the site going; handover done completes it
        updateStage(owner, projectId, painting, "DONE").andExpect(status().isOk());
        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        updateStage(owner, projectId, handover, "DONE").andExpect(jsonPath("$.status").value("DONE"));
        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get("/projects/{id}/history?target=PROJECT", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].action").value("COMPLETED"));

        // Read only now: no stage moves, no new orders or trucks
        updateStage(owner, projectId, painting, "IN_PROGRESS").andExpect(code("PROJECT_NOT_ACTIVE"));
        placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":10,\"rate\":400}]}")
                .andExpect(status().isConflict())
                .andExpect(code("PROJECT_COMPLETED"));
        mvc.perform(post("/projects/{id}/deliveries", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplierId + ",\"item\":\"CEMENT\",\"unit\":\"BAG\",\"rate\":400,"
                                + "\"delivery\":{\"quantity\":10}}"))
                .andExpect(code("PROJECT_COMPLETED"));
    }

    private long createWith(String token, String json) throws Exception {
        return idAt(mvc.perform(post("/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions replaceDetails(String token, long projectId, int floors) throws Exception {
        return mvc.perform(put("/projects/{id}", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Kumar house\",\"projectType\":\"NEW_BUILD\",\"floors\":" + floors + "}"));
    }

    private ResultActions stages(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(token)));
    }

    private ResultActions updateStage(String token, long projectId, long stageId, String status) throws Exception {
        return mvc.perform(put("/projects/{id}/stages/{sid}", projectId, stageId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\"}"));
    }

    private ResultActions signOff(String token, long projectId, long stageId) throws Exception {
        return mvc.perform(post("/projects/{id}/stages/{sid}/sign-off", projectId, stageId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions planStage(String token, long projectId, long stageId, String json) throws Exception {
        return mvc.perform(put("/projects/{id}/stages/{sid}/plan", projectId, stageId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions propose(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions counter(String token, long projectId, long milestoneId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/milestones/{mid}/counter", projectId, milestoneId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions action(String token, long projectId, long milestoneId, String action) throws Exception {
        return mvc.perform(post("/projects/{id}/milestones/{mid}/" + action, projectId, milestoneId)
                .header("Authorization", bearer(token)));
    }
}
