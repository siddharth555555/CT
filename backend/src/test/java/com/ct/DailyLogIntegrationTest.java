package com.ct;

import com.ct.common.Dates;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The contractor's daily "used today" log (F18), its photos, and stock as delivered minus used.
 * Phone numbers here start with 91.
 */
class DailyLogIntegrationTest extends ApiTestSupport {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void contractorLogsUsageAndStockGoesDown() throws Exception {
        String owner = login("9100000001");
        String contractor = login("9100000002");
        String viewer = login("9100000003");
        String outsider = login("9100000009");
        long projectId = createProject(owner, "Kapoor house");
        addMember(owner, projectId, "9100000002", "CONTRACTOR");
        addMember(owner, projectId, "9100000003", "VIEWER");
        LocalDate today = Dates.today();
        LocalDate yesterday = today.minusDays(1);

        // Only once the project has started
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":10}]}")
                .andExpect(status().isConflict())
                .andExpect(code("PROJECT_NOT_ACTIVE"));
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());

        // Contractor logs today; codes are normalized
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"cement\",\"unit\":\"bag\",\"quantity\":10}],"
                + "\"note\":\" Plinth beam \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.items[0].item").value("CEMENT"))
                .andExpect(jsonPath("$.items[0].unit").value("BAG"))
                .andExpect(jsonPath("$.note").value("Plinth beam"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.loggedBy").isNumber());

        // Saving again replaces the whole day
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":12},"
                + "{\"item\":\"SAND\",\"unit\":\"CFT\",\"quantity\":50}]}")
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].quantity").value(12))
                .andExpect(jsonPath("$.note").doesNotExist());

        // A note alone is fine for a day without material (yesterday is still open)
        save(contractor, projectId, yesterday, "{\"note\":\"Rain, no work\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        // Rules
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":1},"
                + "{\"item\":\"cement\",\"unit\":\"BAG\",\"quantity\":2}]}")
                .andExpect(status().isBadRequest())
                .andExpect(code("DUPLICATE_LOG_ITEM"));
        save(contractor, projectId, today, "{\"items\":[],\"note\":\"  \"}").andExpect(code("DAILY_LOG_EMPTY"));
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"GOLD\",\"unit\":\"BAG\",\"quantity\":1}]}")
                .andExpect(code("INVALID_SUPPLY_ITEM"));
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"CUP\",\"quantity\":1}]}")
                .andExpect(code("INVALID_UNIT"));
        save(contractor, projectId, today, "{\"items\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":0}]}")
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("items[0].quantity must be greater than 0"));
        save(contractor, projectId, today.plusDays(1), "{\"note\":\"x\"}")
                .andExpect(status().isConflict())
                .andExpect(code("DAILY_LOG_CLOSED"));
        save(contractor, projectId, today.minusDays(2), "{\"note\":\"x\"}").andExpect(code("DAILY_LOG_CLOSED"));
        mvc.perform(put("/projects/{id}/daily-logs/{d}", projectId, "not-a-date").header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest());

        // Access: viewers read, only LOG_WORK writes, outsiders don't see the project
        save(viewer, projectId, today, "{\"note\":\"x\"}").andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        save(owner, projectId, today, "{\"note\":\"x\"}").andExpect(status().isForbidden());
        mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, today).header("Authorization", bearer(outsider)))
                .andExpect(status().isNotFound())
                .andExpect(code("PROJECT_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, today).header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, today.minusDays(5)).header("Authorization", bearer(viewer)))
                .andExpect(status().isNotFound())
                .andExpect(code("DAILY_LOG_NOT_FOUND"));

        // List, newest first, with search and item filter
        list(viewer, projectId, "")
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].date").value(today.toString()))
                .andExpect(jsonPath("$.items[0].items", hasSize(2)))
                .andExpect(jsonPath("$.items[1].note").value("Rain, no work"));
        list(viewer, projectId, "?item=sand").andExpect(jsonPath("$.total").value(1));
        list(viewer, projectId, "?q=rain").andExpect(jsonPath("$.items[0].date").value(yesterday.toString()));
        list(viewer, projectId, "?q=cem&sort=oldest").andExpect(jsonPath("$.total").value(1));

        // Stock = delivered minus used; an item used but never ordered shows negative
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9100000004\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        String order = placeOrder(owner, projectId, "{\"supplierId\":" + supplierId
                + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":100}]}")
                .andReturn().getResponse().getContentAsString();
        orderAction(owner, projectId, idAt(order, "$.id"), "accept").andExpect(status().isOk());
        deliver(owner, projectId, idAt(order, "$.id"), idAt(order, "$.lines[0].id"), "{\"quantity\":60}")
                .andExpect(status().isOk());
        mvc.perform(get("/projects/{id}/stock", projectId).header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].item").value("CEMENT"))
                .andExpect(jsonPath("$[0].delivered").value(60))
                .andExpect(jsonPath("$[0].used").value(12))
                .andExpect(jsonPath("$[0].inStock").value(48))
                .andExpect(jsonPath("$[1].item").value("SAND"))
                .andExpect(jsonPath("$[1].ordered").value(0))
                .andExpect(jsonPath("$[1].inStock").value(-50));

        // Photos: on a logged, open day, by LOG_WORK only
        long photo = idAt(photo(contractor, projectId, today).andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("DAILY_LOG"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        photo(viewer, projectId, today).andExpect(status().isForbidden());
        photo(contractor, projectId, today.minusDays(5)).andExpect(code("DAILY_LOG_NOT_FOUND"));
        photo(contractor, projectId, yesterday).andExpect(status().isCreated());
        mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, today).header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$.attachments", hasSize(1)))
                .andExpect(jsonPath("$.attachments[0].id").value(photo));
        mvc.perform(get("/projects/{id}/attachments/{aid}/file", projectId, photo).header("Authorization", bearer(viewer)))
                .andExpect(status().isOk());

        // Once the edit window has passed, the day and its photos lock
        String editDays = jdbc.queryForObject(
                "SELECT config_value FROM app_config WHERE config_key = 'daily-log.edit-days'", String.class);
        jdbc.update("UPDATE app_config SET config_value = '0' WHERE config_key = 'daily-log.edit-days'");
        try {
            mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, yesterday).header("Authorization", bearer(viewer)))
                    .andExpect(jsonPath("$.editable").value(false))
                    .andExpect(jsonPath("$.attachments", hasSize(1)));
            save(contractor, projectId, yesterday, "{\"note\":\"late\"}").andExpect(code("DAILY_LOG_CLOSED"));
            photo(contractor, projectId, yesterday).andExpect(status().isConflict()).andExpect(code("ATTACHMENT_LOCKED"));
            long old = idAt(mvc.perform(get("/projects/{id}/daily-logs/{d}", projectId, yesterday)
                    .header("Authorization", bearer(viewer))).andReturn().getResponse().getContentAsString(),
                    "$.attachments[0].id");
            mvc.perform(delete("/projects/{id}/attachments/{aid}", projectId, old)
                            .header("Authorization", bearer(contractor)))
                    .andExpect(code("ATTACHMENT_LOCKED"));
        } finally {
            jdbc.update("UPDATE app_config SET config_value = ? WHERE config_key = 'daily-log.edit-days'", editDays);
        }
    }

    private ResultActions save(String token, long projectId, LocalDate date, String json) throws Exception {
        return mvc.perform(put("/projects/{id}/daily-logs/{d}", projectId, date).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions list(String token, long projectId, String query) throws Exception {
        return mvc.perform(get("/projects/{id}/daily-logs" + query, projectId).header("Authorization", bearer(token)));
    }

    private ResultActions photo(String token, long projectId, LocalDate date) throws Exception {
        return mvc.perform(multipart("/projects/{id}/daily-logs/{d}/attachments", projectId, date)
                .file(new MockMultipartFile("file", "site.jpg", "image/jpeg", JPEG))
                .header("Authorization", bearer(token)));
    }
}
