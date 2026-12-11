package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The site's document vault: upload, search, private documents, new versions, editing and removing.
 * Phone numbers here start with 904.
 */
class DocumentVaultIntegrationTest extends ApiTestSupport {

    private static final byte[] PDF = "%PDF-1.4\n%drawing\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @Test
    void membersFileSearchAndVersionDocuments() throws Exception {
        String owner = login("9040000001");
        String architect = login("9040000002");
        String contractor = login("9040000003");
        String viewer = login("9040000004");
        String outsider = login("9040000009");
        long projectId = createProject(owner, "Verma house");
        addMember(owner, projectId, "9040000002", "ARCHITECT");
        addMember(owner, projectId, "9040000003", "CONTRACTOR");
        addMember(owner, projectId, "9040000004", "VIEWER");
        addSupplier(owner, projectId, "{\"phone\":\"9040000005\",\"items\":[\"CEMENT\"]}");
        String supplier = login("9040000005");

        // Owner files the sanction plan; the category code is normalised
        long sanction = idAt(upload(owner, projectId, file("sanction.pdf", PDF),
                        "title", " Sanction plan ", "category", "approval", "notes", "MCD stamp page 2",
                        "visibility", "EVERYONE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Sanction plan"))
                .andExpect(jsonPath("$.category").value("APPROVAL"))
                .andExpect(jsonPath("$.notes").value("MCD stamp page 2"))
                .andExpect(jsonPath("$.visibility").value("EVERYONE"))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.replacesId").isEmpty())
                .andExpect(jsonPath("$.latest").value(true))
                .andExpect(jsonPath("$.fileName").value("sanction.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.uploadedByName").value("+919040000001"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        // Architect files a drawing; contractor files his own dealer bill, only for himself
        long floorPlan = idAt(upload(architect, projectId, file("ground.pdf", PDF),
                        "title", "Ground floor plan", "category", "DRAWING", "visibility", "EVERYONE")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        long dealerBill = idAt(upload(contractor, projectId, file("bill.jpg", JPEG),
                        "title", "Sharma Traders bill", "category", "BILL", "visibility", "ONLY_ME")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("ONLY_ME"))
                .andReturn().getResponse().getContentAsString(), "$.id");

        // Everyone on site sees the shared papers; only the contractor sees his bill
        list(viewer, projectId, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(floorPlan))
                .andExpect(jsonPath("$.items[1].id").value(sanction));
        list(owner, projectId, "").andExpect(jsonPath("$.items[*].id", not(hasItem((int) dealerBill))));
        list(contractor, projectId, "").andExpect(jsonPath("$.total").value(3));
        download(contractor, projectId, dealerBill).andExpect(status().isOk()).andExpect(content().bytes(JPEG));
        download(owner, projectId, dealerBill).andExpect(status().isNotFound()).andExpect(code("ATTACHMENT_NOT_FOUND"));
        download(viewer, projectId, sanction).andExpect(status().isOk()).andExpect(content().bytes(PDF));
        mvc.perform(get("/projects/{id}/documents/{d}/versions", projectId, dealerBill)
                        .header("Authorization", bearer(owner)))
                .andExpect(code("ATTACHMENT_NOT_FOUND"));

        // Search and filters
        list(viewer, projectId, "q=mcd").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(sanction));
        list(viewer, projectId, "q=ground.pdf").andExpect(jsonPath("$.items[0].id").value(floorPlan));
        list(viewer, projectId, "q=PLAN&category=drawing").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(floorPlan));
        list(viewer, projectId, "category=DRAWING,APPROVAL&sort=oldest")
                .andExpect(jsonPath("$.items[0].id").value(sanction));
        list(contractor, projectId, "uploadedBy=" + idAt(list(contractor, projectId, "category=BILL")
                .andReturn().getResponse().getContentAsString(), "$.items[0].uploadedBy"))
                .andExpect(jsonPath("$.total").value(1));
        list(viewer, projectId, "category=SITE_PLAN").andExpect(code("INVALID_DOCUMENT_CATEGORY"));
        list(viewer, projectId, "from=2026-12-10&to=2026-12-01").andExpect(code("INVALID_DATE_RANGE"));

        // A new version replaces the drawing: only the latest shows unless asked
        long floorPlanV2 = idAt(upload(architect, projectId, file("ground-r2.pdf", PDF),
                        "title", "Ground floor plan", "category", "DRAWING", "visibility", "EVERYONE",
                        "notes", "Stair moved", "replaces", String.valueOf(floorPlan))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.replacesId").value(floorPlan))
                .andReturn().getResponse().getContentAsString(), "$.id");
        list(viewer, projectId, "q=ground").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(floorPlanV2));
        list(viewer, projectId, "q=ground&allVersions=true").andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[1].latest").value(false));
        mvc.perform(get("/projects/{id}/documents/{d}/versions", projectId, floorPlan)
                        .header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(floorPlanV2))
                .andExpect(jsonPath("$[1].id").value(floorPlan));
        upload(owner, projectId, file("again.pdf", PDF), "title", "Ground floor plan", "category", "DRAWING",
                "visibility", "EVERYONE", "replaces", String.valueOf(floorPlan))
                .andExpect(status().isConflict())
                .andExpect(code("DOCUMENT_REPLACED"));
        upload(owner, projectId, file("x.pdf", PDF), "title", "Bill copy", "category", "BILL",
                "visibility", "EVERYONE", "replaces", String.valueOf(dealerBill))
                .andExpect(code("ATTACHMENT_NOT_FOUND"));

        // Removing the newest version brings the old one back
        remove(architect, projectId, floorPlanV2).andExpect(status().isNoContent());
        list(viewer, projectId, "q=ground").andExpect(jsonPath("$.items[0].id").value(floorPlan))
                .andExpect(jsonPath("$.items[0].latest").value(true));

        // Details: uploader only
        edit(owner, projectId, sanction, "{\"title\":\"Sanction plan (approved)\",\"category\":\"APPROVAL\","
                + "\"visibility\":\"EVERYONE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Sanction plan (approved)"))
                .andExpect(jsonPath("$.notes").isEmpty());
        edit(architect, projectId, sanction, "{\"title\":\"x\",\"category\":\"APPROVAL\",\"visibility\":\"EVERYONE\"}")
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        edit(owner, projectId, sanction, "{\"title\":\"x\",\"category\":\"MAP\",\"visibility\":\"EVERYONE\"}")
                .andExpect(code("INVALID_DOCUMENT_CATEGORY"));
        edit(owner, projectId, sanction, "{\"title\":\" \",\"category\":\"APPROVAL\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        edit(contractor, projectId, dealerBill, "{\"title\":\"Sharma Traders bill Dec\",\"category\":\"BILL\","
                + "\"visibility\":\"ONLY_ME\"}")
                .andExpect(status().isOk());

        // The owner's history shows changes, but not what the contractor's private papers are
        mvc.perform(get("/projects/{id}/history?target=ATTACHMENT", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[*].detail", hasItem("private document")))
                .andExpect(jsonPath("$.items[*].detail", hasItem("title Sanction plan -> Sanction plan (approved); "
                        + "notes MCD stamp page 2 -> -")))
                .andExpect(jsonPath("$.items[*].detail", hasItem(containsString("DOCUMENT Ground floor plan (DRAWING, v2)"))))
                .andExpect(jsonPath("$.items[*].detail", not(hasItem(containsString("Sharma")))));

        // Access
        upload(viewer, projectId, file("x.pdf", PDF), "title", "x", "category", "OTHER", "visibility", "EVERYONE")
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        list(supplier, projectId, "").andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));
        list(outsider, projectId, "").andExpect(status().isNotFound()).andExpect(code("PROJECT_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/documents", projectId)).andExpect(status().isUnauthorized());
    }

    @Test
    void uploadChecks() throws Exception {
        String owner = login("9040000011");
        long projectId = createProject(owner, "Gupta house");

        upload(owner, projectId, file("x.pdf", PDF), "category", "DRAWING", "visibility", "EVERYONE")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").value("title must not be blank"));
        upload(owner, projectId, file("x.pdf", PDF), "title", "x", "category", "DRAWING", "visibility", "SOME")
                .andExpect(code("VALIDATION_FAILED"));
        upload(owner, projectId, file("x.pdf", PDF), "title", "x", "category", "MAP", "visibility", "EVERYONE")
                .andExpect(code("INVALID_DOCUMENT_CATEGORY"));
        upload(owner, projectId, file("x.txt", "hello".getBytes(StandardCharsets.US_ASCII)),
                "title", "x", "category", "OTHER", "visibility", "EVERYONE")
                .andExpect(code("INVALID_FILE_TYPE"));
        upload(owner, projectId, file("x.pdf", new byte[0]), "title", "x", "category", "OTHER", "visibility", "EVERYONE")
                .andExpect(code("FILE_REQUIRED"));
        upload(owner, projectId, file("x.pdf", PDF), "title", "x", "category", "OTHER", "visibility", "EVERYONE",
                "replaces", "999999")
                .andExpect(code("ATTACHMENT_NOT_FOUND"));

        // The vault has its own size limit, separate from proof photos
        String maxMb = config("document.max-mb");
        String attachmentMb = config("attachment.max-mb");
        try {
            setConfig("attachment.max-mb", "1");
            setConfig("document.max-mb", "2");
            byte[] mid = Arrays.copyOf(PDF, 1024 * 1024 + 1);
            upload(owner, projectId, file("mid.pdf", mid), "title", "x", "category", "OTHER", "visibility", "EVERYONE")
                    .andExpect(status().isCreated());
            byte[] big = Arrays.copyOf(PDF, 2 * 1024 * 1024 + 1);
            upload(owner, projectId, file("big.pdf", big), "title", "x", "category", "OTHER", "visibility", "EVERYONE")
                    .andExpect(status().isContentTooLarge())
                    .andExpect(code("FILE_TOO_LARGE"));
        } finally {
            setConfig("document.max-mb", maxMb);
            setConfig("attachment.max-mb", attachmentMb);
        }
    }

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    /** POST a document with form fields given as name, value pairs. */
    private ResultActions upload(String token, long projectId, MockMultipartFile file, String... fields)
            throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/projects/{id}/documents", projectId).file(file);
        for (int i = 0; i < fields.length; i += 2) {
            request.param(fields[i], fields[i + 1]);
        }
        return mvc.perform(request.header("Authorization", bearer(token)));
    }

    private ResultActions list(String token, long projectId, String query) throws Exception {
        return mvc.perform(get("/projects/{id}/documents?" + query, projectId).header("Authorization", bearer(token)));
    }

    private ResultActions edit(String token, long projectId, long documentId, String json) throws Exception {
        return mvc.perform(put("/projects/{id}/documents/{d}", projectId, documentId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}
