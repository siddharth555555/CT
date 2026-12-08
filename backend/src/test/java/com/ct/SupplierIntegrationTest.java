package com.ct;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Suppliers: shared across projects by phone, items merged per project, linked on login,
 * and limited access (no project details). Phone numbers here start with 97 to avoid clashes.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SupplierIntegrationTest {

    private static final String SUPPLIER_PHONE = "9700000002";

    @Autowired
    private MockMvc mvc;

    @Test
    void supplierIsSharedMergedLinkedAndLimited() throws Exception {
        String ownerA = login("9700000001");
        String ownerB = login("9700000003");
        String stranger = login("9700000004");
        long projectA = createProject(ownerA, "Verma house");
        long projectB = createProject(ownerB, "Kapoor flat");

        // Added as a contact (no account yet); item codes are upper-cased
        String added = addSupplier(ownerA, projectA, "{\"phone\":\"" + SUPPLIER_PHONE
                + "\",\"name\":\"Ravi\",\"items\":[\"cement\",\"SAND\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ravi"))
                .andExpect(jsonPath("$.registered").value(false))
                .andExpect(jsonPath("$.items", contains("CEMENT", "SAND")))
                .andReturn().getResponse().getContentAsString();
        long supplierId = ((Number) JsonPath.read(added, "$.supplierId")).longValue();

        // Adding again merges items on this project
        addSupplier(ownerA, projectA, "{\"phone\":\"" + SUPPLIER_PHONE + "\",\"items\":[\"STEEL\",\"CEMENT\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", contains("CEMENT", "SAND", "STEEL")));

        // Another project reuses the same supplier but sees only its own items
        addSupplier(ownerB, projectB, "{\"phone\":\"" + SUPPLIER_PHONE + "\",\"name\":\"Other name\",\"items\":[\"BRICKS\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supplierId").value(supplierId))
                .andExpect(jsonPath("$.name").value("Ravi"))
                .andExpect(jsonPath("$.items", contains("BRICKS")));

        // Supplier logs in: linked by phone, sees merged items and project names only
        String supplier = login(SUPPLIER_PHONE);
        mvc.perform(get("/me/supplier").header("Authorization", bearer(supplier)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supplierId").value(supplierId))
                .andExpect(jsonPath("$.items", contains("BRICKS", "CEMENT", "SAND", "STEEL")))
                .andExpect(jsonPath("$.projects", hasSize(2)))
                .andExpect(jsonPath("$.projects[0].name").value("Verma house"));
        mvc.perform(get("/projects").header("Authorization", bearer(supplier)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].myRole").value("SUPPLIER"));
        mvc.perform(get("/projects/{id}/suppliers", projectA).header("Authorization", bearer(ownerA)))
                .andExpect(jsonPath("$[0].registered").value(true));

        // No project details for a supplier: 403, not 404 (they are linked)
        mvc.perform(get("/projects/{id}/members", projectA).header("Authorization", bearer(supplier)))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        mvc.perform(get("/projects/{id}/suppliers", projectA).header("Authorization", bearer(supplier)))
                .andExpect(status().isForbidden());

        // A stranger can't see the project's suppliers and has no supplier profile
        mvc.perform(get("/projects/{id}/suppliers", projectA).header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(code("PROJECT_NOT_FOUND"));
        mvc.perform(get("/me/supplier").header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(code("SUPPLIER_NOT_FOUND"));

        // Removing from project A: supplier loses access there, keeps project B
        mvc.perform(delete("/projects/{id}/suppliers/{sid}", projectA, supplierId)
                        .header("Authorization", bearer(ownerA)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/projects/{id}/members", projectA).header("Authorization", bearer(supplier)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/me/supplier").header("Authorization", bearer(supplier)))
                .andExpect(jsonPath("$.items", contains("BRICKS")))
                .andExpect(jsonPath("$.projects", hasSize(1)));
        mvc.perform(delete("/projects/{id}/suppliers/{sid}", projectA, supplierId)
                        .header("Authorization", bearer(ownerA)))
                .andExpect(status().isNotFound())
                .andExpect(code("SUPPLIER_NOT_FOUND"));
    }

    @Test
    void itemsAndRoleAreValidated() throws Exception {
        String owner = login("9700000011");
        long projectId = createProject(owner, "Singh house");

        addSupplier(owner, projectId, "{\"phone\":\"9700000012\",\"items\":[\"GOLD\"]}")
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_SUPPLY_ITEM"));

        addSupplier(owner, projectId, "{\"phone\":\"9700000012\",\"items\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));

        // SUPPLIER can't be given as a member role
        mvc.perform(post("/projects/{id}/members", projectId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9700000012\",\"role\":\"SUPPLIER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_ROLE"));
    }

    @Test
    void registeredUserIsLinkedWhenAdded() throws Exception {
        String owner = login("9700000021");
        login("9700000022");
        long projectId = createProject(owner, "Bose house");

        addSupplier(owner, projectId, "{\"phone\":\"9700000022\",\"items\":[\"TILES\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registered").value(true));
    }

    // ---------- helpers ----------

    private ResultActions addSupplier(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/suppliers", projectId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private String login(String phone) throws Exception {
        String body = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"otp\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private long createProject(String token, String name) throws Exception {
        String body = mvc.perform(post("/projects").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static ResultMatcher code(String errorCode) {
        return jsonPath("$.code").value(errorCode);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
