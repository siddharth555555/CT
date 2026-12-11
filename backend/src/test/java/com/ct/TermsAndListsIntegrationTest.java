package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Agreements negotiated in rounds, and search / filters / date ranges / paging on list endpoints.
 * Phone numbers here start with 93.
 */
class TermsAndListsIntegrationTest extends ApiTestSupport {

    private static final String TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();

    @Test
    void agreementGoesBackAndForthUntilAccepted() throws Exception {
        String owner = login("9300000001");
        String contractor = login("9300000002");
        String supervisor = login("9300000003");
        long projectId = createProject(owner, "Bhatia house");
        long ownerId = idAt(mvc.perform(get("/me").header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString(), "$.id");
        long contractorId = idAt(addMember(owner, projectId, "9300000002", "CONTRACTOR"), "$.userId");
        addMember(owner, projectId, "9300000003", "SUPERVISOR");

        // Validation and who may propose
        propose(owner, projectId, "{\"partyUserId\":" + contractorId + ",\"title\":\"\",\"terms\":\"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        propose(owner, projectId, "{\"title\":\"Civil work\",\"terms\":\"x\"}")
                .andExpect(code("INVALID_PAYEE"));
        propose(owner, projectId, "{\"partyUserId\":" + ownerId + ",\"title\":\"Civil work\",\"terms\":\"x\"}")
                .andExpect(code("INVALID_PAYEE"));
        propose(supervisor, projectId, "{\"partyUserId\":" + contractorId + ",\"title\":\"Civil work\",\"terms\":\"x\"}")
                .andExpect(status().isForbidden());

        // Round 1: owner hands the terms over
        long id = idAt(propose(owner, projectId, "{\"partyUserId\":" + contractorId + ",\"title\":\"Civil work\","
                        + "\"terms\":\"Labour and material. 8 months.\",\"amount\":3800000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.roundNo").value(1))
                .andExpect(jsonPath("$.partyUserId").value(contractorId))
                .andReturn().getResponse().getContentAsString(), "$.id");
        agreementAction(owner, projectId, id, "accept").andExpect(status().isForbidden());

        // Round 2: contractor suggests changes; then it's the owner's turn, and the contractor can withdraw
        counter(contractor, projectId, id, "{\"title\":\"Civil work\",\"terms\":\"Labour and material. 10 months.\","
                + "\"amount\":4000000,\"note\":\"Monsoon needs 2 more months\"}")
                .andExpect(jsonPath("$.roundNo").value(2))
                .andExpect(jsonPath("$.proposedBy").value(contractorId));
        counter(contractor, projectId, id, "{\"title\":\"Civil work\",\"terms\":\"y\"}")
                .andExpect(status().isForbidden());
        agreementAction(owner, projectId, id, "withdraw").andExpect(status().isForbidden());
        agreementAction(contractor, projectId, id, "withdraw")
                .andExpect(jsonPath("$.status").value("WITHDRAWN"))
                .andExpect(jsonPath("$.decidedBy").value(contractorId));
    }

    @Test
    void agreementRoundsDeclineWithdrawAndFilters() throws Exception {
        String owner = login("9300000011");
        String contractor = login("9300000012");
        String architect = login("9300000013");
        long projectId = createProject(owner, "Gill house");
        long contractorId = idAt(addMember(owner, projectId, "9300000012", "CONTRACTOR"), "$.userId");
        long architectId = idAt(addMember(owner, projectId, "9300000013", "ARCHITECT"), "$.userId");

        long civil = idAt(propose(owner, projectId, "{\"partyUserId\":" + contractorId + ",\"title\":\"Civil work\","
                + "\"terms\":\"8 months\",\"amount\":3800000}").andReturn().getResponse().getContentAsString(), "$.id");
        counter(contractor, projectId, civil, "{\"title\":\"Civil work\",\"terms\":\"10 months\",\"amount\":4000000,"
                + "\"note\":\"Monsoon\"}").andExpect(jsonPath("$.roundNo").value(2));
        counter(owner, projectId, civil, "{\"title\":\"Civil work\",\"terms\":\"9 months\",\"amount\":3900000}")
                .andExpect(jsonPath("$.roundNo").value(3));

        // Waiting for the contractor's answer now, not the owner's
        list(contractor, projectId, "/agreements?waiting=true").andExpect(jsonPath("$.items", hasSize(1)));
        list(owner, projectId, "/agreements?waiting=true").andExpect(jsonPath("$.items", hasSize(0)));

        agreementAction(contractor, projectId, civil, "accept")
                .andExpect(jsonPath("$.status").value("AGREED"))
                .andExpect(jsonPath("$.agreedBy").value(contractorId))
                .andExpect(jsonPath("$.terms").value("9 months"))
                .andExpect(jsonPath("$.amount").value(3900000));
        counter(owner, projectId, civil, "{\"title\":\"Civil work\",\"terms\":\"z\"}")
                .andExpect(code("ACCESS_DENIED"));
        counter(contractor, projectId, civil, "{\"title\":\"Civil work\",\"terms\":\"z\"}")
                .andExpect(code("INVALID_AGREEMENT_STATE"));
        agreementAction(contractor, projectId, civil, "decline").andExpect(code("INVALID_AGREEMENT_STATE"));

        mvc.perform(get("/projects/{id}/agreements/{aid}/rounds", projectId, civil).header("Authorization", bearer(architect)))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].terms").value("8 months"))
                .andExpect(jsonPath("$[1].note").value("Monsoon"))
                .andExpect(jsonPath("$[1].proposedBy").value(contractorId))
                .andExpect(jsonPath("$[2].amount").value(3900000));

        // Architect proposes; owner declines with a note
        long design = idAt(propose(architect, projectId, "{\"partyUserId\":" + architectId + ",\"title\":\"Design\","
                + "\"terms\":\"Drawings\"}").andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/projects/{id}/agreements/{aid}/decline", projectId, design)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Not now\"}"))
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.decisionNote").value("Not now"));

        // Owner proposes then withdraws; the party can't withdraw the owner's round
        long draft = idAt(propose(owner, projectId, "{\"partyUserId\":" + architectId + ",\"title\":\"Interiors\","
                + "\"terms\":\"Kitchen\"}").andReturn().getResponse().getContentAsString(), "$.id");
        agreementAction(architect, projectId, draft, "withdraw").andExpect(status().isForbidden());
        agreementAction(owner, projectId, draft, "withdraw").andExpect(jsonPath("$.status").value("WITHDRAWN"));
        agreementAction(architect, projectId, draft, "accept").andExpect(code("INVALID_AGREEMENT_STATE"));

        // Filters
        list(owner, projectId, "/agreements").andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].title").value("Interiors"));
        list(owner, projectId, "/agreements?sort=oldest&size=1&page=0")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].title").value("Civil work"));
        list(owner, projectId, "/agreements?status=AGREED,DECLINED").andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/agreements?q=KITCH").andExpect(jsonPath("$.items[0].id").value(draft));
        list(owner, projectId, "/agreements?partyUserId=" + architectId).andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/agreements?from=" + TODAY + "&to=" + TODAY).andExpect(jsonPath("$.total").value(3));
        list(owner, projectId, "/agreements?from=2020-01-01&to=2020-01-31").andExpect(jsonPath("$.total").value(0));
        list(owner, projectId, "/agreements?status=NOPE").andExpect(status().isBadRequest());

        // Not found, and not visible from another project
        mvc.perform(get("/projects/{id}/agreements/{aid}", projectId, 999999).header("Authorization", bearer(owner)))
                .andExpect(code("AGREEMENT_NOT_FOUND"));
        long other = createProject(owner, "Other house");
        mvc.perform(get("/projects/{id}/agreements/{aid}", other, civil).header("Authorization", bearer(owner)))
                .andExpect(code("AGREEMENT_NOT_FOUND"));
    }

    @Test
    void ordersAndPaymentsSearchFilterAndPage() throws Exception {
        String owner = login("9300000021");
        long projectId = createProject(owner, "Sethi house");
        long sand = idAt(addSupplier(owner, projectId, "{\"phone\":\"9300000022\",\"name\":\"Sharma Sand\",\"items\":[\"SAND\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        long cement = idAt(addSupplier(owner, projectId, "{\"phone\":\"9300000023\",\"name\":\"Ravi Cement\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");

        long sandOrder = placeOrder(owner, projectId, sand, "SAND", "TRUCK", 4, 4500);
        long cementOrder = placeOrder(owner, projectId, cement, "CEMENT", "BAG", 100, 400);
        placeOrder(owner, projectId, cement, "CEMENT", "BAG", 50, 400);

        // Owner answers for the contact-only sand supplier and records a delivery: waiting for a check
        mvc.perform(post("/projects/{id}/orders/{oid}/accept", projectId, sandOrder).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        String sandBody = mvc.perform(get("/projects/{id}/orders/{oid}", projectId, sandOrder).header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post("/projects/{id}/orders/{oid}/lines/{lid}/delivery", projectId, sandOrder, idAt(sandBody, "$.lines[0].id"))
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isOk());

        list(owner, projectId, "/orders").andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].lines[0].quantity").value(50));
        list(owner, projectId, "/orders?sort=oldest").andExpect(jsonPath("$.items[0].id").value(sandOrder));
        list(owner, projectId, "/orders?size=2&page=1").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.page").value(1));
        list(owner, projectId, "/orders?q=sand").andExpect(jsonPath("$.total").value(1));
        list(owner, projectId, "/orders?q=ravi").andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/orders?q=" + cementOrder).andExpect(jsonPath("$.items[0].id").value(cementOrder));
        list(owner, projectId, "/orders?status=PLACED").andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/orders?unchecked=true").andExpect(jsonPath("$.items[0].id").value(sandOrder))
                .andExpect(jsonPath("$.total").value(1));
        list(owner, projectId, "/orders?supplierId=" + cement).andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/orders?from=" + TODAY).andExpect(jsonPath("$.total").value(3));
        list(owner, projectId, "/orders?to=2020-12-31").andExpect(jsonPath("$.total").value(0));

        // Bad parameters
        list(owner, projectId, "/orders?from=2027-02-01&to=2027-01-01").andExpect(code("INVALID_DATE_RANGE"));
        list(owner, projectId, "/orders?size=500").andExpect(code("VALIDATION_FAILED"));
        list(owner, projectId, "/orders?sort=sideways").andExpect(code("VALIDATION_FAILED"));

        // Payments: filter by mode, date paid and search; sum covers every match, not just the page
        pay(owner, projectId, "{\"orderId\":" + sandOrder + ",\"amount\":5000,\"mode\":\"CASH\",\"kind\":\"ADVANCE\",\"paidOn\":\"2026-11-02\"}");
        pay(owner, projectId, "{\"orderId\":" + sandOrder + ",\"amount\":4000,\"mode\":\"UPI\",\"kind\":\"PART\",\"paidOn\":\"2026-11-20\",\"reference\":\"UPI 7781\"}");
        pay(owner, projectId, "{\"orderId\":" + cementOrder + ",\"amount\":10000,\"mode\":\"UPI\",\"kind\":\"ADVANCE\",\"paidOn\":\"2026-12-01\"}");

        list(owner, projectId, "/payments").andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.sum").value(19000))
                .andExpect(jsonPath("$.items[0].paidOn").value("2026-12-01"));
        list(owner, projectId, "/payments?size=1").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.sum").value(19000));
        list(owner, projectId, "/payments?mode=upi").andExpect(jsonPath("$.sum").value(14000));
        list(owner, projectId, "/payments?from=2026-11-01&to=2026-11-30").andExpect(jsonPath("$.sum").value(9000));
        list(owner, projectId, "/payments?q=7781").andExpect(jsonPath("$.total").value(1));
        list(owner, projectId, "/payments?orderId=" + cementOrder).andExpect(jsonPath("$.sum").value(10000));
        list(owner, projectId, "/payments?kind=ADVANCE").andExpect(jsonPath("$.total").value(2));
        list(owner, projectId, "/payments?kind=ADVANCE,PART").andExpect(jsonPath("$.total").value(3));
        list(owner, projectId, "/payments?mode=BARTER").andExpect(code("INVALID_PAYMENT_MODE"));
    }

    private long placeOrder(String token, long projectId, long supplierId, String item, String unit, int qty, int rate)
            throws Exception {
        return idAt(mvc.perform(post("/projects/{id}/orders", projectId).header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplierId + ",\"lines\":[{\"item\":\"" + item + "\",\"unit\":\""
                                + unit + "\",\"quantity\":" + qty + ",\"rate\":" + rate + "}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void pay(String token, long projectId, String json) throws Exception {
        mvc.perform(post("/projects/{id}/payments", projectId).header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated());
    }

    private ResultActions list(String token, long projectId, String pathAndQuery) throws Exception {
        return mvc.perform(get("/projects/" + projectId + pathAndQuery).header("Authorization", bearer(token)));
    }

    private ResultActions propose(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/agreements", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions counter(String token, long projectId, long id, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/agreements/{aid}/counter", projectId, id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions agreementAction(String token, long projectId, long id, String action) throws Exception {
        return mvc.perform(post("/projects/{id}/agreements/{aid}/" + action, projectId, id)
                .header("Authorization", bearer(token)));
    }
}
