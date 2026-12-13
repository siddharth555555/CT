package com.ct;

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
 * Supplier self sign-up and page, the logged-in marketplace, two-way payments, dealer accounts with lump sums
 * and statement links, reviews, sales, notifications, the per-role home and the admin screens.
 * Phone numbers here start with 88, 87 and 86.
 */
class SupplierMarketIntegrationTest extends ApiTestSupport {

    private static final String PROFILE = "{\"businessName\":\"Gupta Traders\",\"city\":\"Indore\",\"about\":\"Cement and steel\","
            + "\"leadTimeDays\":2,\"citywide\":false,\"pincodes\":[\"452001\",\"452010\"]}";

    @Test
    void supplierPageMarketAndSiteFlow() throws Exception {
        String supplier = login("8800000001");
        String owner = login("8800000002");
        String architect = login("8800000003");

        // A supplier makes their own page; it goes live only once it's complete
        json(post("/me/supplier"), supplier, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.listed").value(false))
                .andExpect(jsonPath("$.missing", not(hasSize(0))));
        json(post("/me/supplier/publish"), supplier, null).andExpect(code("PROFILE_INCOMPLETE"));
        json(put("/me/supplier/profile"), supplier, "{\"businessName\":\"Gupta\",\"citywide\":false,\"pincodes\":[\"0123\"]}")
                .andExpect(code("VALIDATION_FAILED"));
        json(put("/me/supplier/profile"), supplier, PROFILE)
                .andExpect(jsonPath("$.businessName").value("Gupta Traders"))
                .andExpect(jsonPath("$.pincodes", hasSize(2)));
        json(post("/me/supplier/listings"), supplier,
                "{\"category\":\"GOLD\",\"name\":\"Gold bar\",\"unit\":\"KG\",\"rate\":1}")
                .andExpect(code("INVALID_SUPPLY_ITEM"));
        long cementItem = idAt(json(post("/me/supplier/listings"), supplier,
                "{\"category\":\"CEMENT\",\"name\":\"UltraTech PPC\",\"unit\":\"BAG\",\"rate\":390,\"minQty\":50}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        long tempItem = idAt(json(post("/me/supplier/listings"), supplier,
                "{\"category\":\"STEEL\",\"name\":\"TMT 12mm\",\"unit\":\"TON\",\"rate\":62000}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(delete("/me/supplier/listings/{id}", tempItem).header("Authorization", bearer(supplier)))
                .andExpect(status().isNoContent());
        json(put("/me/supplier/listings/{id}", cementItem), supplier,
                "{\"category\":\"CEMENT\",\"name\":\"UltraTech PPC\",\"unit\":\"BAG\",\"rate\":385}")
                .andExpect(jsonPath("$.rate").value(385));
        long supplierId = idAt(json(post("/me/supplier/publish"), supplier, null)
                .andExpect(jsonPath("$.listed").value(true))
                .andExpect(jsonPath("$.missing", hasSize(0)))
                .andReturn().getResponse().getContentAsString(), "$.id");

        // A pure supplier can't browse the market
        mvc.perform(get("/market/suppliers").header("Authorization", bearer(supplier)))
                .andExpect(code("MARKET_NOT_AVAILABLE"));

        // An owner with no site can browse; the phone stays hidden until a site adds the supplier
        mvc.perform(get("/me/home").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.market").value(true))
                .andExpect(jsonPath("$.sites", hasSize(0)));
        mvc.perform(get("/market/suppliers").param("category", "CEMENT").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[?(@.id == " + supplierId + ")].priceFrom").value(hasItem(385.0)));
        mvc.perform(get("/market/suppliers/{id}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.items", hasSize(1)));

        // A site with a pincode in the supplier's area shows "delivers here"
        long projectId = idAt(json(post("/projects"), owner, "{\"name\":\"Verma house\",\"projectType\":\"NEW_BUILD\","
                + "\"floors\":1,\"attributes\":{\"ADDRESS\":\"12 MG Road\",\"CITY\":\"Indore\",\"PINCODE\":\"452001\"}}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        addMember(owner, projectId, "8800000003", "ARCHITECT");
        mvc.perform(get("/market/suppliers").param("projectId", String.valueOf(projectId))
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[?(@.id == " + supplierId + ")].deliversHere").value(hasItem(true)));
        mvc.perform(get("/market/suppliers").header("Authorization", bearer(architect)))
                .andExpect(code("MARKET_NOT_AVAILABLE"));
        mvc.perform(post("/projects/{p}/market/suppliers/{s}/add", projectId, supplierId)
                        .header("Authorization", bearer(architect)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/projects/{p}/market/suppliers/{s}/add", projectId, supplierId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        mvc.perform(get("/market/suppliers/{id}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.phone").value("+918800000001"));

        // Order with an expected date; the supplier is told and sees the site's address once they accept
        String placed = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId + ",\"expectedOn\":\"2027-02-10\","
                + "\"lines\":[{\"item\":\"CEMENT\",\"itemName\":\"UltraTech PPC\",\"unit\":\"BAG\",\"quantity\":100,\"rate\":385}]}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expectedOn").value("2027-02-10"))
                .andExpect(jsonPath("$.lines[0].itemName").value("UltraTech PPC"))
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(placed, "$.id");
        long line = idAt(placed, "$.lines[0].id");
        mvc.perform(get("/me/notifications/unread-count").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.count").value(1));
        mvc.perform(get("/me/home").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.market").value(false))
                .andExpect(jsonPath("$.supplier.newOrders").value(1));
        mvc.perform(get("/projects/{p}/orders/{o}", projectId, orderId).header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.site").doesNotExist());
        json(post("/projects/{p}/orders/{o}/accept", projectId, orderId), supplier, "{\"expectedOn\":\"2027-02-12\"}")
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.expectedOn").value("2027-02-12"))
                .andExpect(jsonPath("$.site.address").value("12 MG Road, Indore, 452001"));

        // Review only after something was delivered; the supplier replies once
        json(put("/projects/{p}/orders/{o}/review", projectId, orderId), owner, "{\"rating\":4,\"comment\":\"Good\"}")
                .andExpect(code("REVIEW_NOT_ALLOWED"));
        deliver(supplier, projectId, orderId, line, "{\"quantity\":100}").andExpect(status().isOk());
        json(put("/projects/{p}/orders/{o}/review", projectId, orderId), owner, "{\"rating\":4,\"comment\":\"On time\"}")
                .andExpect(jsonPath("$.rating").value(4));
        long reviewId = idAt(mvc.perform(get("/me/supplier/reviews").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andReturn().getResponse().getContentAsString(), "$[0].id");
        json(post("/me/supplier/reviews/{id}/reply", reviewId), supplier, "{\"reply\":\"Thank you\"}")
                .andExpect(jsonPath("$.reply").value("Thank you"));
        json(post("/me/supplier/reviews/{id}/reply", reviewId), supplier, "{\"reply\":\"Again\"}")
                .andExpect(code("REVIEW_ALREADY_REPLIED"));
        mvc.perform(get("/market/suppliers/{id}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.reviews[0].reply").value("Thank you"));

        // Sales view counts this CT order
        mvc.perform(get("/me/supplier/sales").param("groupBy", "category").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.rows[0].key").value("CEMENT"))
                .andExpect(jsonPath("$.total").value(38500));
    }

    @Test
    void twoWayPaymentsLumpSumOpeningBalanceAndStatement() throws Exception {
        String supplier = login("8700000001");
        String owner = login("8700000002");
        json(post("/me/supplier"), supplier, null);
        json(put("/me/supplier/profile"), supplier, PROFILE);
        long projectId = createProject(owner, "Joshi house");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"8700000001\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");

        long first = deliveredOrder(owner, supplier, projectId, supplierId, 100);   // 40000
        long second = deliveredOrder(owner, supplier, projectId, supplierId, 10);   // 4000

        // Old dues from before CT
        json(post("/projects/{p}/suppliers/{s}/opening-balance", projectId, supplierId), owner,
                "{\"amount\":5000,\"note\":\"Old khata\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.opening").value(true));
        mvc.perform(get("/me/dealers/{s}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.totals.delivered").value(49000))
                .andExpect(jsonPath("$.totals.due").value(49000));

        // One lump sum is split oldest first; anything beyond what's owed is refused
        json(post("/me/dealers/{s}/lump-sum", supplierId), owner, "{\"amount\":60000,\"mode\":\"UPI\"}")
                .andExpect(code("OVERPAYMENT"));
        String lump = json(post("/me/dealers/{s}/lump-sum", supplierId), owner, "{\"amount\":42000,\"mode\":\"UPI\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parts", hasSize(2)))
                .andExpect(jsonPath("$.parts[0].orderId").value(first))
                .andExpect(jsonPath("$.parts[0].amount").value(40000))
                .andExpect(jsonPath("$.parts[0].kind").value("FINAL"))
                .andExpect(jsonPath("$.parts[1].orderId").value(second))
                .andExpect(jsonPath("$.parts[1].amount").value(2000))
                .andExpect(jsonPath("$.parts[1].state").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        long firstPart = idAt(lump, "$.parts[0].id");
        mvc.perform(get("/me/dealers/{s}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.totals.paid").value(0))
                .andExpect(jsonPath("$.totals.pending").value(42000));

        // The supplier sees what waits for them and answers
        mvc.perform(get("/me/supplier/tally").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.waiting").value(2));
        paymentAnswer(supplier, projectId, firstPart, "confirm").andExpect(jsonPath("$.state").value("CONFIRMED"));
        mvc.perform(get("/me/notifications").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].type").value("PAYMENT_CONFIRMED"));

        // The supplier can also enter money they got; the buyer confirms it
        long receipt = idAt(json(post("/projects/{p}/orders/{o}/receipts", projectId, second), supplier,
                "{\"amount\":1000,\"mode\":\"CASH\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/projects/{p}/receipts", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(post("/projects/{p}/receipts/{r}/confirm", projectId, receipt).header("Authorization", bearer(supplier)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/projects/{p}/receipts/{r}/confirm", projectId, receipt).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(post("/projects/{p}/receipts/{r}/reject", projectId, receipt).header("Authorization", bearer(owner)))
                .andExpect(code("INVALID_RECEIPT_STATE"));
        mvc.perform(get("/me/dealers/{s}", supplierId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.totals.paid").value(41000))
                .andExpect(jsonPath("$.totals.pending").value(2000));

        // A statement link opens without login and stops working once it expires
        String token = idAtText(json(post("/me/dealers/{s}/statement", supplierId), owner, null)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.token");
        mvc.perform(get("/statements/{t}", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.paid").value(41000));
        jdbc.update("UPDATE statement_link SET expires_at = ? WHERE token = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)), token);
        mvc.perform(get("/statements/{t}", token)).andExpect(code("STATEMENT_NOT_FOUND"));

        // Opening balances stay out of sales
        mvc.perform(get("/me/supplier/sales").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.total").value(44000));
    }

    @Test
    void adminCategoriesReportsAndHiding() throws Exception {
        String supplier = login("8600000001");
        String owner = login("8600000002");
        String admin = login("8600000009");
        setConfig("platform.admins", "+918600000009");
        try {
            json(post("/me/supplier"), supplier, null);
            json(put("/me/supplier/profile"), supplier, PROFILE);
            json(post("/me/supplier/listings"), supplier,
                    "{\"category\":\"SAND\",\"name\":\"River sand\",\"unit\":\"BRASS\",\"rate\":5000}");
            long supplierId = idAt(json(post("/me/supplier/publish"), supplier, null)
                    .andReturn().getResponse().getContentAsString(), "$.id");

            mvc.perform(get("/admin/suppliers").header("Authorization", bearer(owner))).andExpect(status().isForbidden());
            mvc.perform(get("/me/home").header("Authorization", bearer(admin))).andExpect(jsonPath("$.admin").value(true));

            json(post("/admin/categories"), admin, "{\"code\":\"SOLAR\",\"label\":\"Solar panels\"}")
                    .andExpect(jsonPath("$[?(@.code == 'SOLAR')].label").value(hasItem("Solar panels")));
            mvc.perform(get("/categories").header("Authorization", bearer(supplier)))
                    .andExpect(jsonPath("$[?(@.code == 'GLASS_ALUMINIUM')].label")
                            .value(hasItem("Glass, mirrors and aluminium")));

            json(post("/market/suppliers/{id}/report", supplierId), owner, "{\"reason\":\"Fake page\"}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/admin/reports").header("Authorization", bearer(admin)))
                    .andExpect(jsonPath("$.items[0].detail").value(org.hamcrest.Matchers.containsString("Fake page")));

            json(post("/admin/suppliers/{id}/hide", supplierId), admin, "{\"reason\":\"Reported as fake\"}")
                    .andExpect(status().isNoContent());
            mvc.perform(get("/market/suppliers").header("Authorization", bearer(owner)))
                    .andExpect(jsonPath("$[?(@.id == " + supplierId + ")]", hasSize(0)));
            mvc.perform(get("/me/home").header("Authorization", bearer(supplier)))
                    .andExpect(jsonPath("$.supplier.hiddenReason").value("Reported as fake"));
            mvc.perform(post("/admin/suppliers/{id}/unhide", supplierId).header("Authorization", bearer(admin)))
                    .andExpect(status().isNoContent());
            mvc.perform(get("/market/suppliers").header("Authorization", bearer(owner)))
                    .andExpect(jsonPath("$[?(@.id == " + supplierId + ")]", hasSize(1)));
            mvc.perform(get("/admin/audit").header("Authorization", bearer(admin)))
                    .andExpect(jsonPath("$.items", not(hasSize(0))));

            // Notifications can be read one by one or all at once
            long note = idAt(mvc.perform(get("/me/notifications").header("Authorization", bearer(supplier)))
                    .andReturn().getResponse().getContentAsString(), "$.items[0].id");
            mvc.perform(post("/me/notifications/{id}/read", note).header("Authorization", bearer(supplier)))
                    .andExpect(status().isNoContent());
            mvc.perform(post("/me/notifications/read-all").header("Authorization", bearer(supplier)))
                    .andExpect(status().isNoContent());
            mvc.perform(get("/me/notifications/unread-count").header("Authorization", bearer(supplier)))
                    .andExpect(jsonPath("$.count").value(0));
        } finally {
            setConfig("platform.admins", "");
        }
    }

    /** Places, accepts and delivers an order of cement bags at 400 a bag; returns the order id. */
    private long deliveredOrder(String owner, String supplier, long projectId, long supplierId, int bags) throws Exception {
        String placed = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":" + bags + ",\"rate\":400}]}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(placed, "$.id");
        orderAction(supplier, projectId, orderId, "accept").andExpect(status().isOk());
        deliver(supplier, projectId, orderId, idAt(placed, "$.lines[0].id"), "{\"quantity\":" + bags + "}")
                .andExpect(status().isOk());
        return orderId;
    }

    private ResultActions json(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               String token, String body) throws Exception {
        request.header("Authorization", bearer(token));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static String idAtText(String body, String path) {
        return com.jayway.jsonpath.JsonPath.read(body, path);
    }
}
