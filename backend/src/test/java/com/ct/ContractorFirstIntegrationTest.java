package com.ct;

import com.ct.common.Dates;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contractor-first sites: a contractor sets up a site (site lead), logs trucks as they arrive, and keeps
 * his own material money on a labour + material job. Phone numbers here start with 903.
 */
class ContractorFirstIntegrationTest extends ApiTestSupport {

    @Test
    void contractorSetsUpTheSiteAndInvitesTheOwner() throws Exception {
        String contractor = login("9030000001");
        long projectId = idAt(createAs(contractor, "CONTRACTOR", "9030000002")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.myRole").value("CONTRACTOR"))
                .andExpect(jsonPath("$.siteLead").value(true))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/projects").header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$[?(@.id == " + projectId + ")].siteLead").value(hasItem(true)));
        String members = mvc.perform(get("/projects/{id}/members", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].role").value("OWNER"))
                .andExpect(jsonPath("$[1].joined").value(false))
                .andReturn().getResponse().getContentAsString();
        long ownerMember = idAt(members, "$[1].memberId");

        // He starts work, keeps the daily log, adds people and edits the site, but can't add or remove an owner
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(contractor)))
                .andExpect(status().isOk());
        mvc.perform(put("/projects/{id}/daily-logs/{date}", projectId, Dates.today())
                        .header("Authorization", bearer(contractor)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":5}]}"))
                .andExpect(status().isOk());
        addMember(contractor, projectId, "9030000003", "SUPERVISOR");
        mvc.perform(post("/projects/{id}/members", projectId).header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"9030000004\",\"role\":\"OWNER\"}"))
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        mvc.perform(delete("/projects/{id}/members/{mid}", projectId, ownerMember).header("Authorization", bearer(contractor)))
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        mvc.perform(put("/projects/{id}", projectId).header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kohli house\",\"projectType\":\"NEW_BUILD\",\"floors\":2,"
                                + "\"contractType\":\"LABOUR_MATERIAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.floors").value(2));

        // A supervisor isn't a lead: no adding people
        String supervisor = login("9030000003");
        mvc.perform(post("/projects/{id}/members", projectId).header("Authorization", bearer(supervisor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"9030000005\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden());

        // The owner joins and is in charge of owners and the lead
        String owner = login("9030000002");
        mvc.perform(get("/projects/{id}", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.myRole").value("OWNER"))
                .andExpect(jsonPath("$.siteLead").value(false));
        mvc.perform(get("/projects/{id}/history?target=PROJECT", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[?(@.action == 'CREATED')].detail")
                        .value(hasItem("Kohli site, set up by the contractor")));

        // Without an owner's phone the site starts with no owner; the lead can add the first one
        long solo = idAt(createAs(contractor, "CONTRACTOR", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        addMember(contractor, solo, "9030000006", "OWNER");

        createAs(contractor, "VIEWER", null).andExpect(status().isBadRequest()).andExpect(code("INVALID_CREATOR_ROLE"));
        createAs(contractor, "CONTRACTOR", "9030000001").andExpect(status().isConflict()).andExpect(code("ALREADY_MEMBER"));
    }

    @Test
    void trucksAreLoggedOnArrivalAndMaterialMoneyStaysWithItsBuyer() throws Exception {
        String contractor = login("9030000011");
        long projectId = idAt(createAs(contractor, "CONTRACTOR", "9030000012").andReturn().getResponse()
                .getContentAsString(), "$.id");
        String owner = login("9030000012");
        long contractorId = idAt(mvc.perform(get("/me").header("Authorization", bearer(contractor)))
                .andReturn().getResponse().getContentAsString(), "$.id");
        long dealer = idAt(addSupplier(contractor, projectId, "{\"phone\":\"9030000013\",\"name\":\"Jain Cement\","
                + "\"items\":[\"CEMENT\"]}").andReturn().getResponse().getContentAsString(), "$.supplierId");

        // A truck of cement arrives with no order: one step makes the order and the truck
        String order = truckArrived(contractor, projectId, "{\"supplierId\":" + dealer + ",\"item\":\"CEMENT\","
                + "\"unit\":\"BAG\",\"rate\":400,\"delivery\":{\"quantity\":100,\"billNo\":\"JC-7\","
                + "\"billAmount\":45000}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.boughtBy").value("CONTRACTOR"))
                .andExpect(jsonPath("$.lines[0].quantity").value(100))
                .andExpect(jsonPath("$.lines[0].rate").value(400))
                .andExpect(jsonPath("$.lines[0].billAmount").value(45000))
                .andExpect(jsonPath("$.lines[0].deliveries", hasSize(1)))
                .andExpect(jsonPath("$.money.total").value(40000))
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(order, "$.id");
        truckArrived(contractor, projectId, "{\"supplierId\":999999,\"item\":\"CEMENT\",\"unit\":\"BAG\","
                + "\"delivery\":{\"quantity\":1}}").andExpect(status().isNotFound()).andExpect(code("SUPPLIER_NOT_FOUND"));
        truckArrived(contractor, projectId, "{\"supplierId\":" + dealer + ",\"item\":\"CEMENT\",\"unit\":\"BAG\"}")
                .andExpect(status().isBadRequest());

        // The owner sees what came, not the contractor's rates, bill amount or payments
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.lines[0].deliveredQty").value(100))
                .andExpect(jsonPath("$.lines[0].deliveries", hasSize(1)))
                .andExpect(jsonPath("$.lines[0].rate").doesNotExist())
                .andExpect(jsonPath("$.lines[0].billAmount").doesNotExist())
                .andExpect(jsonPath("$.money").doesNotExist());
        mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[*].type", not(hasItem("BILL_ABOVE_DELIVERED"))));
        mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$[*].type", hasItem("BILL_ABOVE_DELIVERED")));
        mvc.perform(put("/projects/{id}/orders/{oid}/lines/{lid}/bill", projectId, orderId, idAt(order, "$.lines[0].id"))
                        .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billNo\":\"X\",\"billAmount\":1}"))
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));

        // Only the contractor pays his dealer, and only he sees that payment
        pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":1000,\"mode\":\"UPI\",\"kind\":\"PART\"}")
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        pay(contractor, projectId, "{\"orderId\":" + orderId + ",\"amount\":10000,\"mode\":\"CASH\",\"kind\":\"PART\"}")
                .andExpect(status().isCreated());

        // Payment terms: the owner pays the contractor, who can also record what he received
        long terms = idAt(mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Plinth\",\"amount\":100000,\"payeeUserId\":" + contractorId + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/projects/{id}/milestones/{mid}/accept", projectId, terms).header("Authorization", bearer(contractor)))
                .andExpect(status().isOk());
        pay(contractor, projectId, "{\"milestoneId\":" + terms + ",\"amount\":50000,\"mode\":\"CASH\",\"kind\":\"ADVANCE\"}")
                .andExpect(status().isCreated());
        pay(owner, projectId, "{\"milestoneId\":" + terms + ",\"amount\":20000,\"mode\":\"UPI\",\"kind\":\"PART\"}")
                .andExpect(status().isCreated());

        mvc.perform(get("/projects/{id}/payments", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.sum").value(70000));
        mvc.perform(get("/projects/{id}/payments", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.sum").value(80000));
        mvc.perform(get("/projects/{id}/summary", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.paidTotal").value(70000));

        // Anything the owner orders himself stays his: he sees and pays it
        long ownOrder = idAt(placeOrder(owner, projectId, "{\"supplierId\":" + dealer
                        + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":10,\"rate\":390}]}")
                .andExpect(jsonPath("$.boughtBy").value("OWNER"))
                .andExpect(jsonPath("$.money.total").value(3900))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, ownOrder).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.lines[0].rate").value(390))
                .andExpect(jsonPath("$.money").doesNotExist());
    }

    @Test
    void whoeverPlacedAnOrderAcceptsItForADealerNotOnTheApp() throws Exception {
        String owner = login("9030000021");
        String contractor = login("9030000022");
        long projectId = createProject(owner, "Bhatia house");
        addMember(owner, projectId, "9030000022", "CONTRACTOR");
        long contact = idAt(addSupplier(owner, projectId, "{\"phone\":\"9030000023\",\"items\":[\"SAND\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String lines = ",\"lines\":[{\"item\":\"SAND\",\"unit\":\"CFT\",\"quantity\":100}]}";

        long byContractor = idAt(placeOrder(contractor, projectId, "{\"supplierId\":" + contact + lines)
                .andReturn().getResponse().getContentAsString(), "$.id");
        orderAction(contractor, projectId, byContractor, "accept")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Not his order: no
        long byOwner = idAt(placeOrder(owner, projectId, "{\"supplierId\":" + contact + lines)
                .andReturn().getResponse().getContentAsString(), "$.id");
        orderAction(contractor, projectId, byOwner, "accept")
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));

        // Once the dealer is on the app, the dealer answers
        login("9030000023");
        long later = idAt(placeOrder(contractor, projectId, "{\"supplierId\":" + contact + lines)
                .andReturn().getResponse().getContentAsString(), "$.id");
        orderAction(contractor, projectId, later, "reject")
                .andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
    }

    private ResultActions createAs(String token, String role, String ownerPhone) throws Exception {
        return mvc.perform(post("/projects").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Kohli site\",\"projectType\":\"NEW_BUILD\",\"floors\":1,"
                        + "\"contractType\":\"LABOUR_MATERIAL\",\"myRole\":\"" + role + "\""
                        + (ownerPhone == null ? "" : ",\"ownerPhone\":\"" + ownerPhone + "\"") + "}"));
    }

    private ResultActions truckArrived(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/deliveries", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}
