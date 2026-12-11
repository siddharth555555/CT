package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage plan templates: save a site's plan as your own template, then set up a new site from the standard
 * plan, a template, a copy of another site, or an empty plan. Phone numbers here start with 952.
 */
class StageTemplateIntegrationTest extends ApiTestSupport {

    /** NEW_BUILD with one floor. */
    private static final int PLAN_SIZE = 22;

    @Test
    void savedTemplateBuildsNewSitesAndFollowsFloors() throws Exception {
        String owner = login("9520000001");
        long villa = createProject(owner, "Villa A");
        mvc.perform(get("/projects/{id}", villa).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.planName").value("Standard"));
        String plan = stages(owner, villa).andReturn().getResponse().getContentAsString();
        long soilTest = idAt(plan, "$[0].id");
        long design = idAt(plan, "$[1].id");
        long sitePrep = idAt(plan, "$[6].id");
        long slab = idAt(plan, "$[11].id");

        // Fit the plan: skip soil test, rename design, add a per-floor stage and a once-only stage
        skip(owner, villa, soilTest).andExpect(status().isOk());
        mvc.perform(put("/projects/{id}/stages/{sid}/details", villa, design).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Naksha\",\"role\":\"ARCHITECT\",\"waitDays\":0}"))
                .andExpect(status().isOk());
        add(owner, villa, "{\"name\":\"Lift shaft\",\"role\":\"CONTRACTOR\",\"waitDays\":0,\"floor\":0,"
                + "\"afterStageId\":" + slab + "}").andExpect(jsonPath("$.stageCode").value("CUSTOM_1"));
        add(owner, villa, "{\"name\":\"Borewell\",\"role\":\"CONTRACTOR\",\"waitDays\":0,"
                + "\"afterStageId\":" + sitePrep + "}").andExpect(jsonPath("$.stageCode").value("CUSTOM_2"));

        // Save it under a name; the name is the caller's own and can't repeat
        saveAs(owner, villa, "My villa").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("My villa"))
                .andExpect(jsonPath("$.stages").value(PLAN_SIZE + 2));
        saveAs(owner, villa, "My villa").andExpect(status().isConflict()).andExpect(code("TEMPLATE_EXISTS"));
        saveAs(owner, villa, " ").andExpect(status().isBadRequest());
        templates(owner).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("My villa"))
                .andExpect(jsonPath("$[0].projectType").value("NEW_BUILD"));

        // A new two-floor site from it: skips, names and own stages come along, per-floor stages repeat
        long next = create(owner, "Villa B", 2, "\"planSource\":\"TEMPLATE\",\"planTemplate\":\"My villa\"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planName").value("My villa"))
                .andReturn().getResponse().getContentAsString().transform(b -> idAt(b, "$.id"));
        stages(owner, next)
                .andExpect(jsonPath("$", hasSize(PLAN_SIZE + 2 + 4)))
                .andExpect(jsonPath("$[0].status").value("SKIPPED"))
                .andExpect(jsonPath("$[1].name").value("Naksha"))
                .andExpect(jsonPath("$[7].name").value("Borewell"))
                .andExpect(jsonPath("$[?(@.name == 'Lift shaft')].floor", containsInAnyOrder(0, 1)))
                .andExpect(jsonPath("$[-1].stageCode").value("HANDOVER"));

        // More floors later: the site's own per-floor stage repeats too; a new stage gets a fresh code
        mvc.perform(put("/projects/{id}", next).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Villa B\",\"projectType\":\"NEW_BUILD\",\"floors\":3}"))
                .andExpect(status().isOk());
        stages(owner, next)
                .andExpect(jsonPath("$", hasSize(PLAN_SIZE + 2 + 8)))
                .andExpect(jsonPath("$[?(@.name == 'Lift shaft')].floor", containsInAnyOrder(0, 1, 2)))
                .andExpect(jsonPath("$[0].status").value("SKIPPED"));
        add(owner, next, "{\"name\":\"Gate\",\"role\":\"CONTRACTOR\",\"waitDays\":0}")
                .andExpect(jsonPath("$.stageCode").value("CUSTOM_3"));

        // Rename and delete the template; sites built from it keep their plan and plan name
        mvc.perform(put("/me/stage-templates/{name}", "My villa").header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Villa plan\"}"))
                .andExpect(jsonPath("$.name").value("Villa plan"));
        templates(owner).andExpect(jsonPath("$[*].name", contains("Villa plan")));
        mvc.perform(delete("/me/stage-templates/{name}", "Villa plan").header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/me/stage-templates/{name}", "Villa plan").header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound()).andExpect(code("TEMPLATE_NOT_FOUND"));
        templates(owner).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/projects/{id}", next).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.planName").value("My villa"));
        stages(owner, next).andExpect(jsonPath("$", hasSize(PLAN_SIZE + 2 + 8 + 1)));

        mvc.perform(get("/projects/{id}/history?target=PROJECT", villa).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[*].action", hasItems("SAVED")));
    }

    @Test
    void copyAnotherSiteOrStartEmpty() throws Exception {
        String owner = login("9520000011");
        String stranger = login("9520000012");
        long first = createProject(owner, "Kapoor house");
        long soilTest = idAt(stages(owner, first).andReturn().getResponse().getContentAsString(), "$[0].id");
        skip(owner, first, soilTest).andExpect(status().isOk());
        saveAs(owner, first, "Mine").andExpect(status().isCreated());

        // Copy of a site the caller is on
        long copy = create(owner, "Kapoor annexe", 1, "\"planSource\":\"SITE\",\"planFromProjectId\":" + first)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planName").value("Copy of Kapoor house"))
                .andReturn().getResponse().getContentAsString().transform(b -> idAt(b, "$.id"));
        stages(owner, copy).andExpect(jsonPath("$", hasSize(PLAN_SIZE)))
                .andExpect(jsonPath("$[0].status").value("SKIPPED"));

        // Empty: only handover, stages are added by hand
        long empty = create(owner, "Shop fit-out", 1, "\"planSource\":\"EMPTY\"")
                .andExpect(jsonPath("$.planName").value("Empty"))
                .andReturn().getResponse().getContentAsString().transform(b -> idAt(b, "$.id"));
        stages(owner, empty).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].stageCode").value("HANDOVER"));

        // Missing source details; someone else's site or template looks like it doesn't exist
        create(owner, "X", 1, "\"planSource\":\"TEMPLATE\"")
                .andExpect(status().isBadRequest()).andExpect(code("PLAN_SOURCE_REQUIRED"));
        create(owner, "X", 1, "\"planSource\":\"SITE\"").andExpect(code("PLAN_SOURCE_REQUIRED"));
        create(stranger, "X", 1, "\"planSource\":\"SITE\",\"planFromProjectId\":" + first)
                .andExpect(status().isNotFound()).andExpect(code("PROJECT_NOT_FOUND"));
        create(stranger, "X", 1, "\"planSource\":\"TEMPLATE\",\"planTemplate\":\"Mine\"")
                .andExpect(status().isNotFound()).andExpect(code("TEMPLATE_NOT_FOUND"));
        templates(stranger).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/projects").header("Authorization", bearer(stranger)))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/me/stage-templates")).andExpect(status().isUnauthorized());
    }

    private ResultActions create(String token, String name, int floors, String planFields) throws Exception {
        return mvc.perform(post("/projects").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"projectType\":\"NEW_BUILD\",\"floors\":" + floors + ","
                        + planFields + "}"));
    }

    private ResultActions saveAs(String token, long projectId, String name) throws Exception {
        return mvc.perform(post("/projects/{id}/stages/save-as-template", projectId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    private ResultActions templates(String token) throws Exception {
        return mvc.perform(get("/me/stage-templates").header("Authorization", bearer(token)));
    }

    private ResultActions stages(String token, long projectId) throws Exception {
        return mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(token)));
    }

    private ResultActions add(String token, long projectId, String json) throws Exception {
        return mvc.perform(post("/projects/{id}/stages", projectId).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions skip(String token, long projectId, long stageId) throws Exception {
        return mvc.perform(delete("/projects/{id}/stages/{sid}", projectId, stageId)
                .header("Authorization", bearer(token)));
    }
}
