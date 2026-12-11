package com.ct;

import com.ct.common.Dates;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Mismatch alerts (F23) and the owner's daily summary (F24). Phone numbers here start with 99.
 */
class ReportIntegrationTest extends ApiTestSupport {

    @Test
    void alertsAndDailySummary() throws Exception {
        String owner = login("9900000001");
        String contractor = login("9900000002");
        String supervisor = login("9900000003");
        String viewer = login("9900000004");
        String outsider = login("9900000009");
        long projectId = createProject(owner, "Iyer house");
        addMember(owner, projectId, "9900000002", "CONTRACTOR");
        addMember(owner, projectId, "9900000003", "SUPERVISOR");
        addMember(owner, projectId, "9900000004", "VIEWER");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9900000005\",\"items\":[\"CEMENT\",\"SAND\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String supplier = login("9900000005");
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        LocalDate today = Dates.today();
        LocalDate fiveDaysAgo = today.minusDays(5);

        // Nothing yet
        alerts(viewer, projectId).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

        // Cement delivered 5 days ago and never checked; sand delivered today and disputed
        String order = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId + ",\"lines\":["
                + "{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":100,\"rate\":400},"
                + "{\"item\":\"SAND\",\"unit\":\"CFT\",\"quantity\":200,\"rate\":50}]}")
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(order, "$.id");
        long cement = idAt(order, "$.lines[0].id");
        long sand = idAt(order, "$.lines[1].id");
        orderAction(supplier, projectId, orderId, "accept").andExpect(status().isOk());
        long cementTruck = idAt(deliver(supplier, projectId, orderId, cement,
                        "{\"quantity\":30,\"deliveredOn\":\"" + fiveDaysAgo + "\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[0].id");
        long sandTruck = idAt(deliver(supplier, projectId, orderId, sand, "{\"quantity\":100}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.lines[1].deliveries[0].id");
        deliveryAction(supervisor, projectId, orderId, sandTruck, "dispute").andExpect(status().isOk());

        // Contractor logs more cement than arrived
        mvc.perform(put("/projects/{id}/daily-logs/{d}", projectId, today).header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":40}],\"note\":\"Columns\"}"))
                .andExpect(status().isOk());

        alerts(viewer, projectId)
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].type").value("OVERUSED"))
                .andExpect(jsonPath("$[0].item").value("CEMENT"))
                .andExpect(jsonPath("$[0].quantity").value(10))
                .andExpect(jsonPath("$[1].type").value("DELIVERY_UNCONFIRMED"))
                .andExpect(jsonPath("$[1].lineId").value(cement))
                .andExpect(jsonPath("$[1].deliveryId").value(cementTruck))
                .andExpect(jsonPath("$[1].since").value(fiveDaysAgo.toString()))
                .andExpect(jsonPath("$[2].type").value("DELIVERY_DISPUTED"))
                .andExpect(jsonPath("$[2].orderId").value(orderId));

        // Checking the cement clears its alert; overuse stays
        truckPhoto(supervisor, projectId, orderId, cementTruck);
        deliveryAction(supervisor, projectId, orderId, cementTruck, "confirm").andExpect(status().isOk());
        alerts(owner, projectId)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].type").value("DELIVERY_DISPUTED"));

        // Access
        alerts(supplier, projectId).andExpect(status().isForbidden());
        alerts(outsider, projectId).andExpect(status().isNotFound()).andExpect(code("PROJECT_NOT_FOUND"));

        // A stage starts and a payment is made today
        long foundation = idAt(mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString(), "$[8].id");
        mvc.perform(put("/projects/{id}/stages/{sid}", projectId, foundation).header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":5000,\"mode\":\"UPI\",\"kind\":\"ADVANCE\"}")
                .andExpect(status().isCreated());

        summary(owner, projectId, "")
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.log.note").value("Columns"))
                .andExpect(jsonPath("$.log.items[0].quantity").value(40))
                .andExpect(jsonPath("$.deliveries", hasSize(1)))
                .andExpect(jsonPath("$.deliveries[0].item").value("SAND"))
                .andExpect(jsonPath("$.deliveries[0].deliveryId").value(sandTruck))
                .andExpect(jsonPath("$.deliveries[0].quantity").value(100))
                .andExpect(jsonPath("$.deliveries[0].status").value("DISPUTED"))
                .andExpect(jsonPath("$.stages", hasSize(1)))
                .andExpect(jsonPath("$.stages[0].id").value(foundation))
                .andExpect(jsonPath("$.stages[0].started").value(true))
                .andExpect(jsonPath("$.payments", hasSize(1)))
                .andExpect(jsonPath("$.paidTotal").value(5000))
                .andExpect(jsonPath("$.alerts", hasSize(2)));

        // Money only for VIEW_PAYMENTS; an earlier day has its own deliveries and no log
        summary(viewer, projectId, "")
                .andExpect(jsonPath("$.payments").doesNotExist())
                .andExpect(jsonPath("$.paidTotal").doesNotExist())
                .andExpect(jsonPath("$.log.note").value("Columns"));
        summary(owner, projectId, "?date=" + fiveDaysAgo)
                .andExpect(jsonPath("$.log").doesNotExist())
                .andExpect(jsonPath("$.deliveries[0].item").value("CEMENT"))
                .andExpect(jsonPath("$.deliveries[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.stages", hasSize(0)))
                .andExpect(jsonPath("$.payments", hasSize(0)))
                .andExpect(jsonPath("$.paidTotal").value(0));
        summary(owner, projectId, "?date=yesterday").andExpect(status().isBadRequest());
        summary(supplier, projectId, "").andExpect(status().isForbidden());

        // All of the above is in the owner's history (F05)
        mvc.perform(get("/projects/{id}/history?target=STAGE,PAYMENT,DAILY_LOG,ORDER", projectId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[*].action", containsInAnyOrder(
                        "RECORDED", "STATUS_CHANGED", "CREATED", "ACCEPTED", "PLACED")))
                .andExpect(jsonPath("$.items[?(@.target == 'DAILY_LOG')].detail",
                        contains(today + ": CEMENT 40 BAG; note: Columns")));
    }

    private ResultActions alerts(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(token)));
    }

    private ResultActions summary(String token, long projectId, String query)
            throws Exception {
        return mvc.perform(get("/projects/{id}/summary" + query, projectId).header("Authorization", bearer(token)));
    }
}
