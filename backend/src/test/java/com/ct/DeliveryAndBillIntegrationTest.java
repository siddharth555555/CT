package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Deliveries one truck at a time (F16): each truck checked on its own, corrections, location; and bill
 * amounts (F14) with the bill-above-delivered alert. Phone numbers here start with 901.
 */
class DeliveryAndBillIntegrationTest extends ApiTestSupport {

    @Test
    void trucksAreCheckedOneByOneAndCanBeCorrected() throws Exception {
        String owner = login("9010000001");
        String supervisor = login("9010000002");
        long projectId = createProject(owner, "Arora house");
        addMember(owner, projectId, "9010000002", "SUPERVISOR");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9010000003\",\"items\":[\"SAND\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String supplier = login("9010000003");
        String order = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"SAND\",\"unit\":\"CFT\",\"quantity\":300,\"rate\":50}]}")
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(order, "$.id");
        long line = idAt(order, "$.lines[0].id");
        orderAction(supplier, projectId, orderId, "accept").andExpect(status().isOk());

        // Two trucks on one line; the first one shares where the phone was
        long first = idAt(deliver(supplier, projectId, orderId, line,
                        "{\"quantity\":100,\"latitude\":28.4595,\"longitude\":77.0266}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].deliveries[0].latitude").value(28.4595))
                .andExpect(jsonPath("$.lines[0].deliveries[0].longitude").value(77.0266))
                .andExpect(jsonPath("$.lines[0].deliveries[0].recordedBy").isNumber())
                .andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[0].id");
        long second = idAt(deliver(supplier, projectId, orderId, line, "{\"quantity\":120}")
                .andExpect(jsonPath("$.lines[0].deliveredQty").value(220))
                .andExpect(jsonPath("$.lines[0].deliveries", hasSize(2)))
                .andExpect(jsonPath("$.lines[0].deliveries[1].latitude").doesNotExist())
                .andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[1].id");

        // Confirming needs a photo of the truck
        deliveryAction(supervisor, projectId, orderId, first, "confirm")
                .andExpect(status().isConflict()).andExpect(code("TRUCK_PHOTO_REQUIRED"));
        truckPhoto(supervisor, projectId, orderId, first);
        truckPhoto(supervisor, projectId, orderId, second);

        // Site confirms the first, disputes the second: the line shows the dispute
        deliveryAction(supervisor, projectId, orderId, first, "confirm").andExpect(status().isOk());
        deliveryAction(supervisor, projectId, orderId, second, "dispute")
                .andExpect(jsonPath("$.lines[0].deliveries[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.lines[0].deliveries[1].status").value("DISPUTED"))
                .andExpect(jsonPath("$.lines[0].deliveryStatus").value("DISPUTED"));
        deliveryAction(supervisor, projectId, orderId, second, "confirm")
                .andExpect(status().isConflict()).andExpect(code("INVALID_DELIVERY_STATE"));
        mvc.perform(get("/projects/{id}/stock", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].delivered").value(220))
                .andExpect(jsonPath("$[0].confirmed").value(100));
        mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("DELIVERY_DISPUTED"))
                .andExpect(jsonPath("$[0].deliveryId").value(second))
                .andExpect(jsonPath("$[0].quantity").value(120));

        // The dealer recounts: 90, not 120. It goes back to the site; the history keeps both numbers
        correct(supplier, projectId, orderId, second, "{\"quantity\":90}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].deliveredQty").value(190))
                .andExpect(jsonPath("$.lines[0].deliveries[1].quantity").value(90))
                .andExpect(jsonPath("$.lines[0].deliveries[1].status").value("RECORDED"))
                .andExpect(jsonPath("$.lines[0].deliveries[1].checkedBy").doesNotExist())
                .andExpect(jsonPath("$.lines[0].deliveryStatus").value("RECORDED"));
        mvc.perform(get("/projects/{id}/orders?unchecked=true", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/projects/{id}/history?target=DELIVERY&targetId=" + second, projectId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].action").value("CORRECTED"))
                .andExpect(jsonPath("$.items[0].detail").value("quantity 120 -> 90"))
                .andExpect(jsonPath("$.items[1].action").value("DISPUTED"))
                .andExpect(jsonPath("$.items[2].action").value("RECORDED"));
        deliveryAction(supervisor, projectId, orderId, second, "confirm").andExpect(status().isOk());
        mvc.perform(get("/projects/{id}/orders?unchecked=true", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.total").value(0));

        // Rules on corrections and new trucks
        correct(supplier, projectId, orderId, first, "{\"quantity\":80}")
                .andExpect(status().isConflict()).andExpect(code("INVALID_DELIVERY_STATE"));
        long third = idAt(deliver(supplier, projectId, orderId, line, "{\"quantity\":10}")
                .andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[2].id");
        correct(supplier, projectId, orderId, third, "{\"quantity\":200}")
                .andExpect(status().isConflict()).andExpect(code("DELIVERY_EXCEEDS_ORDER"));
        correct(supplier, projectId, orderId, 999999L, "{\"quantity\":5}")
                .andExpect(status().isNotFound()).andExpect(code("DELIVERY_NOT_FOUND"));
        correct(supplier, projectId, orderId, third, "{\"quantity\":0}").andExpect(code("VALIDATION_FAILED"));
        deliveryAction(supervisor, projectId, orderId, 999999L, "confirm").andExpect(code("DELIVERY_NOT_FOUND"));
        deliver(supplier, projectId, orderId, line, "{\"quantity\":5,\"latitude\":28.1}")
                .andExpect(status().isBadRequest()).andExpect(code("INVALID_LOCATION"));
        deliver(supplier, projectId, orderId, line, "{\"quantity\":5,\"latitude\":95,\"longitude\":77}")
                .andExpect(code("VALIDATION_FAILED"));
        correct(supervisor, projectId, orderId, third, "{\"quantity\":12}").andExpect(status().isOk());
        String viewer = login("9010000004");
        addMember(owner, projectId, "9010000004", "VIEWER");
        correct(viewer, projectId, orderId, third, "{\"quantity\":11}").andExpect(status().isForbidden());

        // Only the owner can reject a truck already confirmed: it goes back to disputed, out of confirmed stock
        deliveryAction(supervisor, projectId, orderId, first, "dispute")
                .andExpect(status().isConflict()).andExpect(code("INVALID_DELIVERY_STATE"));
        deliveryAction(owner, projectId, orderId, first, "dispute")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].deliveries[0].status").value("DISPUTED"));
        mvc.perform(get("/projects/{id}/stock", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].confirmed").value(90));
        mvc.perform(get("/projects/{id}/history?target=DELIVERY&targetId=" + first, projectId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].action").value("REJECTED"))
                .andExpect(jsonPath("$.items[0].detail").value("order " + orderId + ": SAND 100 CFT, after it was confirmed"));
        deliveryAction(owner, projectId, orderId, first, "dispute")
                .andExpect(status().isConflict()).andExpect(code("INVALID_DELIVERY_STATE"));
    }

    @Test
    void billAmountsAndTheBillAboveDeliveredAlert() throws Exception {
        String owner = login("9010000011");
        String contractor = login("9010000012");
        long projectId = createProject(owner, "Chawla house");
        addMember(owner, projectId, "9010000012", "CONTRACTOR");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9010000013\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String supplier = login("9010000013");
        String order = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":100,\"rate\":400}]}")
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(order, "$.id");
        long line = idAt(order, "$.lines[0].id");
        orderAction(supplier, projectId, orderId, "accept").andExpect(status().isOk());

        // 50 bags arrive (worth 20000) with a bill for 22000
        deliver(supplier, projectId, orderId, line,
                "{\"quantity\":50,\"billNo\":\"INV-7\",\"billDate\":\"2027-01-05\",\"billAmount\":22000}")
                .andExpect(jsonPath("$.lines[0].billAmount").value(22000))
                .andExpect(jsonPath("$.lines[0].deliveredAmount").value(20000))
                .andExpect(jsonPath("$.lines[0].billAboveDelivered").value(true))
                .andExpect(jsonPath("$.billed").value(22000));
        mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[*].type", hasItem("BILL_ABOVE_DELIVERED")))
                .andExpect(jsonPath("$[?(@.type == 'BILL_ABOVE_DELIVERED')].amount", hasItem(2000.0)))
                .andExpect(jsonPath("$[?(@.type == 'BILL_ABOVE_DELIVERED')].lineId", hasItem((int) line)));

        // The contractor sees the order but not its money totals
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.billed").doesNotExist());

        // Corrected bill: the alert goes away
        bill(supplier, projectId, orderId, line, "{\"billNo\":\"INV-7\",\"billDate\":\"2027-01-05\",\"billAmount\":20000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].billAboveDelivered").value(false));
        mvc.perform(get("/projects/{id}/alerts", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[?(@.type == 'BILL_ABOVE_DELIVERED')]", hasSize(0)));
        mvc.perform(get("/projects/{id}/history?target=ORDER_LINE", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].action").value("BILL_SET"))
                .andExpect(jsonPath("$.items[0].detail").value("order " + orderId + " CEMENT: amount 22000 -> 20000"));

        // Input checks
        bill(supplier, projectId, orderId, line, "{\"billNo\":\"INV-7\",\"billAmount\":-5}")
                .andExpect(status().isBadRequest()).andExpect(code("VALIDATION_FAILED"));
        bill(supplier, projectId, orderId, line, "{\"billAmount\":5}").andExpect(code("VALIDATION_FAILED"));
    }

    private ResultActions correct(String token, long projectId, long orderId, long deliveryId, String json)
            throws Exception {
        return mvc.perform(put("/projects/{id}/orders/{oid}/deliveries/{did}", projectId, orderId, deliveryId)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions bill(String token, long projectId, long orderId, long lineId, String json) throws Exception {
        return mvc.perform(put("/projects/{id}/orders/{oid}/lines/{lid}/bill", projectId, orderId, lineId)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
