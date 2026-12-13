package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Orders with delivery and bill tracking on lines, stock, and payments against orders and milestones.
 * Phone numbers here start with 94.
 */
class OrderPaymentIntegrationTest extends ApiTestSupport {

    @Test
    void orderDeliveryBillStockAndPaymentFlow() throws Exception {
        String owner = login("9400000001");
        String contractor = login("9400000002");
        String supervisor = login("9400000003");
        long projectId = createProject(owner, "Bansal house");
        addMember(owner, projectId, "9400000002", "CONTRACTOR");
        addMember(owner, projectId, "9400000003", "SUPERVISOR");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9400000004\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        addSupplier(owner, projectId, "{\"phone\":\"9400000005\",\"items\":[\"SAND\"]}");
        String supplier = login("9400000004");
        String otherSupplier = login("9400000005");

        // Contractor places the order; they can't see money
        String placed = placeOrder(contractor, projectId, "{\"supplierId\":" + supplierId + ",\"lines\":["
                + "{\"item\":\"cement\",\"unit\":\"bag\",\"quantity\":100,\"rate\":400},"
                + "{\"item\":\"STEEL\",\"unit\":\"TON\",\"quantity\":2,\"rate\":60000}]}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.lines[0].item").value("CEMENT"))
                .andExpect(jsonPath("$.lines[0].amount").value(40000))
                .andExpect(jsonPath("$.money").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(placed, "$.id");
        long cementLine = idAt(placed, "$.lines[0].id");
        long steelLine = idAt(placed, "$.lines[1].id");

        // Ordered items are merged into the supplier's list for this project
        mvc.perform(get("/projects/{id}/suppliers", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].items", containsInAnyOrder("CEMENT", "STEEL")));

        // Each supplier sees only their own orders
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(otherSupplier)))
                .andExpect(status().isNotFound())
                .andExpect(code("ORDER_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/orders", projectId).header("Authorization", bearer(otherSupplier)))
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/projects/{id}/orders", projectId).header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].money.total").value(160000));

        // Delivery only after the supplier accepts
        deliver(supplier, projectId, orderId, cementLine, "{\"quantity\":10}")
                .andExpect(status().isConflict())
                .andExpect(code("INVALID_ORDER_STATE"));
        orderAction(supplier, projectId, orderId, "accept")
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Advance before any delivery: it counts only once the supplier says they got it
        long advance = idAt(pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":20000,\"mode\":\"upi\",\"kind\":\"ADVANCE\","
                + "\"reference\":\"UTR123\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mode").value("UPI"))
                .andExpect(jsonPath("$.state").value("PENDING"))
                .andExpect(jsonPath("$.paidOn").isNotEmpty())
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.money.paid").value(0))
                .andExpect(jsonPath("$.money.pending").value(20000));
        paymentAnswer(owner, projectId, advance, "confirm").andExpect(code("PAYMENT_NOT_FOUND"));
        paymentAnswer(supplier, projectId, advance, "confirm")
                .andExpect(jsonPath("$.state").value("CONFIRMED"));
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.money.paid").value(20000))
                .andExpect(jsonPath("$.money.balance").value(140000))
                .andExpect(jsonPath("$.money.status").value("ADVANCE_PAID"))
                .andExpect(jsonPath("$.payments", hasSize(1)));

        // Part delivery with the bill; can't go past the ordered quantity
        long truck = idAt(deliver(supplier, projectId, orderId, cementLine,
                "{\"quantity\":60,\"deliveredOn\":\"2027-03-01\",\"billNo\":\"B-101\",\"billDate\":\"2027-03-01\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTLY_DELIVERED"))
                .andExpect(jsonPath("$.lines[0].deliveredQty").value(60))
                .andExpect(jsonPath("$.lines[0].deliveryStatus").value("RECORDED"))
                .andExpect(jsonPath("$.lines[0].deliveries", hasSize(1)))
                .andExpect(jsonPath("$.lines[0].deliveries[0].status").value("RECORDED"))
                .andExpect(jsonPath("$.lines[0].billNo").value("B-101"))
                .andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[0].id");
        deliver(supplier, projectId, orderId, cementLine, "{\"quantity\":50}")
                .andExpect(status().isConflict())
                .andExpect(code("DELIVERY_EXCEEDS_ORDER"));

        // Site confirms, once the truck has a photo; a supplier can't
        deliveryAction(supplier, projectId, orderId, truck, "confirm").andExpect(status().isForbidden());
        truckPhoto(supervisor, projectId, orderId, truck);
        deliveryAction(supervisor, projectId, orderId, truck, "confirm")
                .andExpect(jsonPath("$.lines[0].deliveryStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.lines[0].deliveries[0].checkedBy").isNumber());

        mvc.perform(get("/projects/{id}/stock", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].item").value("CEMENT"))
                .andExpect(jsonPath("$[0].ordered").value(100))
                .andExpect(jsonPath("$[0].delivered").value(60))
                .andExpect(jsonPath("$[0].confirmed").value(60))
                .andExpect(jsonPath("$[1].delivered").value(0));

        // Rest delivered (a member can record for the supplier)
        deliver(supplier, projectId, orderId, cementLine, "{\"quantity\":40}").andExpect(status().isOk());
        deliver(supervisor, projectId, orderId, steelLine, "{\"quantity\":2}")
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.money").doesNotExist());
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.money.status").value("PARTLY_PAID"));

        // Payment checks
        pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":200000,\"mode\":\"CASH\",\"kind\":\"FINAL\"}")
                .andExpect(status().isConflict())
                .andExpect(code("OVERPAYMENT"));
        pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":10,\"mode\":\"BITCOIN\",\"kind\":\"PART\"}")
                .andExpect(code("INVALID_PAYMENT_MODE"));
        pay(owner, projectId, "{\"amount\":10,\"mode\":\"CASH\",\"kind\":\"PART\"}")
                .andExpect(code("INVALID_PAYMENT_TARGET"));
        pay(contractor, projectId, "{\"orderId\":" + orderId + ",\"amount\":10,\"mode\":\"CASH\",\"kind\":\"PART\"}")
                .andExpect(status().isForbidden());
        long last = idAt(pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":140000,\"mode\":\"CHEQUE\",\"kind\":\"FINAL\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        // Nothing more can be recorded while the cheque waits for the supplier
        pay(owner, projectId, "{\"orderId\":" + orderId + ",\"amount\":1,\"mode\":\"CASH\",\"kind\":\"PART\"}")
                .andExpect(code("OVERPAYMENT"));
        paymentAnswer(supplier, projectId, last, "not-received")
                .andExpect(jsonPath("$.state").value("NOT_RECEIVED"));
        paymentAnswer(supplier, projectId, last, "confirm")
                .andExpect(jsonPath("$.state").value("CONFIRMED"));
        paymentAnswer(supplier, projectId, last, "not-received").andExpect(code("INVALID_PAYMENT_STATE"));
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.money.status").value("PAID"))
                .andExpect(jsonPath("$.money.balance").value(0));

        mvc.perform(get("/projects/{id}/payments", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.sum").isNumber());
        // The contractor's ledger holds only his own money: none on a job where the owner buys material
        mvc.perform(get("/projects/{id}/payments", projectId).header("Authorization", bearer(contractor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void rejectCancelValidationAndMilestonePayments() throws Exception {
        String owner = login("9400000011");
        String contractor = login("9400000012");
        long projectId = createProject(owner, "Chawla house");
        long contractorId = idAt(addMember(owner, projectId, "9400000012", "CONTRACTOR"), "$.userId");
        // Contact-only supplier: no account, so the owner responds for them
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9400000013\",\"items\":[\"SAND\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String sandOrder = "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"SAND\",\"unit\":\"BRASS\",\"quantity\":3}]}";

        placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"SAND\",\"unit\":\"BUCKET\",\"quantity\":3}]}")
                .andExpect(code("INVALID_UNIT"));
        placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"GOLD\",\"unit\":\"KG\",\"quantity\":3}]}")
                .andExpect(code("INVALID_SUPPLY_ITEM"));
        placeOrder(owner, projectId, "{\"supplierId\":999999,\"lines\":[{\"item\":\"SAND\",\"unit\":\"KG\",\"quantity\":1}]}")
                .andExpect(code("SUPPLIER_NOT_FOUND"));
        placeOrder(owner, projectId, "{\"supplierId\":" + supplierId + ",\"lines\":[]}")
                .andExpect(code("VALIDATION_FAILED"));

        // Rejected order: no payments, not in stock
        long rejected = idAt(placeOrder(owner, projectId, sandOrder).andReturn().getResponse().getContentAsString(), "$.id");
        orderAction(owner, projectId, rejected, "reject").andExpect(jsonPath("$.status").value("REJECTED"));
        pay(owner, projectId, "{\"orderId\":" + rejected + ",\"amount\":10,\"mode\":\"CASH\",\"kind\":\"ADVANCE\"}")
                .andExpect(code("INVALID_ORDER_STATE"));

        // Accepted then cancelled by the buyer
        String placed = placeOrder(contractor, projectId, sandOrder).andReturn().getResponse().getContentAsString();
        long cancelled = idAt(placed, "$.id");
        orderAction(owner, projectId, cancelled, "accept").andExpect(jsonPath("$.status").value("ACCEPTED"));
        orderAction(contractor, projectId, cancelled, "cancel").andExpect(jsonPath("$.status").value("CANCELLED"));
        orderAction(contractor, projectId, cancelled, "cancel").andExpect(code("INVALID_ORDER_STATE"));
        mvc.perform(get("/projects/{id}/stock", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(0)));

        // No rate yet: total unknown, any amount allowed
        long open = idAt(placeOrder(owner, projectId, sandOrder).andReturn().getResponse().getContentAsString(), "$.id");
        pay(owner, projectId, "{\"orderId\":" + open + ",\"amount\":5000,\"mode\":\"CASH\",\"kind\":\"ADVANCE\"}")
                .andExpect(status().isCreated());
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, open).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.money.total").doesNotExist())
                .andExpect(jsonPath("$.money.status").value("ADVANCE_PAID"));

        // Milestone payments: only once both sides agreed
        long milestoneId = idAt(mvc.perform(post("/projects/{id}/milestones", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Mobilisation\",\"amount\":100000,\"payeeUserId\":" + contractorId + "}"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        pay(owner, projectId, "{\"milestoneId\":" + milestoneId + ",\"amount\":100,\"mode\":\"CASH\",\"kind\":\"ADVANCE\"}")
                .andExpect(code("INVALID_MILESTONE_STATE"));
        mvc.perform(post("/projects/{id}/milestones/{mid}/accept", projectId, milestoneId)
                        .header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.status").value("AGREED"));
        pay(owner, projectId, "{\"milestoneId\":" + milestoneId
                + ",\"amount\":30000,\"mode\":\"BANK_TRANSFER\",\"kind\":\"ADVANCE\",\"paidOn\":\"2027-01-05\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paidOn").value("2027-01-05"));
        mvc.perform(get("/projects/{id}/milestones", projectId).header("Authorization", bearer(contractor)))
                .andExpect(jsonPath("$.items[0].money.paid").value(30000))
                .andExpect(jsonPath("$.items[0].money.balance").value(70000))
                .andExpect(jsonPath("$.items[0].money.status").value("ADVANCE_PAID"));
        pay(owner, projectId, "{\"milestoneId\":" + milestoneId + ",\"orderId\":" + open
                + ",\"amount\":1,\"mode\":\"CASH\",\"kind\":\"PART\"}")
                .andExpect(code("INVALID_PAYMENT_TARGET"));
    }
}
