package com.ct;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Photos and PDFs on deliveries, bills, stages and milestone payment requests (F19).
 * Phone numbers here start with 92.
 */
class AttachmentIntegrationTest extends ApiTestSupport {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    private static final byte[] PDF = "%PDF-1.4\n%test bill\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deliveryPhotosAndBillsOnOrderLines() throws Exception {
        String owner = login("9200000001");
        String supervisor = login("9200000002");
        String viewer = login("9200000003");
        String outsider = login("9200000009");
        long projectId = createProject(owner, "Kapoor house");
        addMember(owner, projectId, "9200000002", "SUPERVISOR");
        addMember(owner, projectId, "9200000003", "VIEWER");
        long supplierId = idAt(addSupplier(owner, projectId, "{\"phone\":\"9200000004\",\"items\":[\"CEMENT\"]}")
                .andReturn().getResponse().getContentAsString(), "$.supplierId");
        addSupplier(owner, projectId, "{\"phone\":\"9200000005\",\"items\":[\"SAND\"]}");
        String supplier = login("9200000004");
        String otherSupplier = login("9200000005");

        String placed = mvc.perform(post("/projects/{id}/orders", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplierId
                                + ",\"lines\":[{\"item\":\"CEMENT\",\"unit\":\"BAG\",\"quantity\":50,\"rate\":400}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].attachments", hasSize(0)))
                .andReturn().getResponse().getContentAsString();
        long orderId = idAt(placed, "$.id");
        long lineId = idAt(placed, "$.lines[0].id");
        mvc.perform(post("/projects/{id}/orders/{oid}/accept", projectId, orderId).header("Authorization", bearer(supplier)))
                .andExpect(status().isOk());
        long truck = idAt(deliver(supplier, projectId, orderId, lineId, "{\"quantity\":50}")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.lines[0].deliveries[0].id");

        // The dealer attaches a truck photo and the bill
        long photo = idAt(truckUpload(supplier, projectId, orderId, truck, file("folder/truck.jpg", JPEG))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("DELIVERY"))
                .andExpect(jsonPath("$.fileName").value("truck.jpg"))
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.sizeBytes").value(JPEG.length))
                .andExpect(jsonPath("$.uploadedBy").isNumber())
                .andReturn().getResponse().getContentAsString(), "$.id");
        // The browser's content type is ignored: the bytes say PDF
        long bill = idAt(billUpload(supplier, projectId, orderId, lineId,
                        new MockMultipartFile("file", "bill.jpg", "image/jpeg", PDF))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("BILL"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.lines[0].attachments", hasSize(1)))
                .andExpect(jsonPath("$.lines[0].attachments[0].id").value(bill))
                .andExpect(jsonPath("$.lines[0].deliveries[0].attachments", hasSize(1)))
                .andExpect(jsonPath("$.lines[0].deliveries[0].attachments[0].id").value(photo));
        mvc.perform(get("/projects/{id}/orders", projectId).header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$.items[0].lines[0].attachments", hasSize(1)))
                .andExpect(jsonPath("$.items[0].lines[0].deliveries[0].attachments", hasSize(1)));

        // Anyone who can see the order can open the file
        download(viewer, projectId, photo)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(content().bytes(JPEG));
        download(supervisor, projectId, bill).andExpect(content().bytes(PDF));

        // Another supplier can't reach this order or its files; outsiders can't see the project
        truckUpload(otherSupplier, projectId, orderId, truck, file("x.jpg", JPEG))
                .andExpect(status().isNotFound())
                .andExpect(code("ORDER_NOT_FOUND"));
        billUpload(otherSupplier, projectId, orderId, lineId, file("x.jpg", JPEG)).andExpect(code("ORDER_NOT_FOUND"));
        download(otherSupplier, projectId, photo).andExpect(code("ORDER_NOT_FOUND"));
        download(outsider, projectId, photo).andExpect(status().isNotFound()).andExpect(code("PROJECT_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/attachments/{aid}/file", projectId, photo))
                .andExpect(status().isUnauthorized());
        truckUpload(viewer, projectId, orderId, truck, file("x.jpg", JPEG))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));

        // Input checks
        truckUpload(supervisor, projectId, orderId, truck,
                file("notes.txt", "hello".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isBadRequest())
                .andExpect(code("INVALID_FILE_TYPE"));
        truckUpload(supervisor, projectId, orderId, truck, file("empty.jpg", new byte[0]))
                .andExpect(code("FILE_REQUIRED"));
        mvc.perform(multipart("/projects/{id}/orders/{oid}/deliveries/{did}/attachments", projectId, orderId, truck)
                        .header("Authorization", bearer(supervisor)))
                .andExpect(status().isBadRequest())
                .andExpect(code("FILE_REQUIRED"));
        billUpload(supervisor, projectId, orderId, 999999L, file("x.jpg", JPEG))
                .andExpect(code("ORDER_LINE_NOT_FOUND"));
        truckUpload(supervisor, projectId, orderId, 999999L, file("x.jpg", JPEG))
                .andExpect(code("DELIVERY_NOT_FOUND"));

        // Only the uploader removes
        remove(supervisor, projectId, photo).andExpect(status().isForbidden()).andExpect(code("ACCESS_DENIED"));

        // Once the site confirms the truck, its photos lock; the bill can still change
        deliveryAction(supervisor, projectId, orderId, truck, "confirm").andExpect(status().isOk());
        truckUpload(supplier, projectId, orderId, truck, file("late.jpg", JPEG))
                .andExpect(status().isConflict())
                .andExpect(code("ATTACHMENT_LOCKED"));
        remove(supplier, projectId, photo).andExpect(code("ATTACHMENT_LOCKED"));
        remove(supplier, projectId, bill).andExpect(status().isNoContent());
        download(owner, projectId, bill).andExpect(status().isNotFound()).andExpect(code("ATTACHMENT_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/orders/{oid}", projectId, orderId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.lines[0].attachments", hasSize(0)))
                .andExpect(jsonPath("$.lines[0].deliveries[0].attachments", hasSize(1)));

        // Every upload and removal is in the history
        mvc.perform(get("/projects/{id}/history?target=ATTACHMENT", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].action").value("REMOVED"))
                .andExpect(jsonPath("$.items[0].targetId").value(bill));
    }

    @Test
    void stagePhotosAndPaymentRequestProof() throws Exception {
        String owner = login("9200000011");
        String contractor = login("9200000012");
        String engineer = login("9200000013");
        String architect = login("9200000014");
        String viewer = login("9200000015");
        long projectId = createProject(owner, "Menon house");
        long contractorId = idAt(addMember(owner, projectId, "9200000012", "CONTRACTOR"), "$.userId");
        addMember(owner, projectId, "9200000013", "ENGINEER");
        addMember(owner, projectId, "9200000014", "ARCHITECT");
        addMember(owner, projectId, "9200000015", "VIEWER");
        long foundation = idAt(mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(owner)))
                .andReturn().getResponse().getContentAsString(), "$[8].id");
        mvc.perform(post("/projects/{id}/start", projectId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());

        // Stage photos: the stage's role, its sign-off role and the owner; not other roles
        long stagePhoto = idAt(stageUpload(contractor, projectId, foundation, file("rebar.jpg", JPEG))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("SIGN_OFF"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        stageUpload(engineer, projectId, foundation, file("check.jpg", JPEG)).andExpect(status().isCreated());
        stageUpload(architect, projectId, foundation, file("x.jpg", JPEG))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        stageUpload(viewer, projectId, foundation, file("x.jpg", JPEG)).andExpect(status().isForbidden());
        stageUpload(owner, projectId, 999999L, file("x.jpg", JPEG)).andExpect(code("STAGE_NOT_FOUND"));
        mvc.perform(get("/projects/{id}/stages", projectId).header("Authorization", bearer(viewer)))
                .andExpect(jsonPath("$[8].attachments", hasSize(2)))
                .andExpect(jsonPath("$[8].attachments[0].fileName").value("rebar.jpg"));
        download(viewer, projectId, stagePhoto).andExpect(content().bytes(JPEG));

        // Stage done: its photos lock
        mvc.perform(put("/projects/{id}/stages/{sid}", projectId, foundation).header("Authorization", bearer(contractor))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"));
        mvc.perform(post("/projects/{id}/stages/{sid}/sign-off", projectId, foundation)
                        .header("Authorization", bearer(engineer)))
                .andExpect(jsonPath("$.attachments", hasSize(2)));
        mvc.perform(put("/projects/{id}/stages/{sid}", projectId, foundation).header("Authorization", bearer(contractor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(jsonPath("$.status").value("DONE"));
        stageUpload(contractor, projectId, foundation, file("late.jpg", JPEG)).andExpect(code("ATTACHMENT_LOCKED"));
        remove(contractor, projectId, stagePhoto).andExpect(code("ATTACHMENT_LOCKED"));

        // Payment request proof: only the payee, only once terms are agreed
        long pay = idAt(mvc.perform(post("/projects/{id}/milestones", projectId).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Foundation\",\"amount\":100000,\"payeeUserId\":" + contractorId
                                + ",\"stageId\":" + foundation + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        milestoneUpload(contractor, projectId, pay, file("work.jpg", JPEG)).andExpect(code("ATTACHMENT_LOCKED"));
        milestoneAction(contractor, projectId, pay, "accept").andExpect(status().isOk());
        long proof = idAt(milestoneUpload(contractor, projectId, pay, file("work.jpg", JPEG))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("PAYMENT_REQUEST"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        milestoneUpload(owner, projectId, pay, file("x.jpg", JPEG)).andExpect(status().isForbidden());
        milestoneUpload(architect, projectId, pay, file("x.jpg", JPEG))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));

        // Limits come from app_config, read live
        String maxCount = config("attachment.max-per-item");
        String maxMb = config("attachment.max-mb");
        try {
            setConfig("attachment.max-per-item", "1");
            milestoneUpload(contractor, projectId, pay, file("second.jpg", JPEG))
                    .andExpect(status().isConflict())
                    .andExpect(code("TOO_MANY_ATTACHMENTS"));
            setConfig("attachment.max-per-item", maxCount);
            setConfig("attachment.max-mb", "1");
            byte[] big = Arrays.copyOf(JPEG, 1024 * 1024 + 1);
            milestoneUpload(contractor, projectId, pay, file("big.jpg", big))
                    .andExpect(status().isContentTooLarge())
                    .andExpect(code("FILE_TOO_LARGE"));
        } finally {
            setConfig("attachment.max-per-item", maxCount);
            setConfig("attachment.max-mb", maxMb);
        }

        milestoneAction(contractor, projectId, pay, "request").andExpect(jsonPath("$.attachments", hasSize(1)));
        mvc.perform(get("/projects/{id}/milestones", projectId).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.items[0].attachments[0].id").value(proof));

        // Approved: proof locks
        milestoneAction(owner, projectId, pay, "approve").andExpect(jsonPath("$.status").value("APPROVED"));
        milestoneUpload(contractor, projectId, pay, file("more.jpg", JPEG)).andExpect(code("ATTACHMENT_LOCKED"));
        remove(contractor, projectId, proof).andExpect(code("ATTACHMENT_LOCKED"));
        mvc.perform(get("/projects/{id}/attachments/{aid}/file", projectId, 999999L).header("Authorization", bearer(owner)))
                .andExpect(code("ATTACHMENT_NOT_FOUND"));
    }

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    private ResultActions billUpload(String token, long projectId, long orderId, long lineId,
                                     MockMultipartFile file) throws Exception {
        return mvc.perform(upload("/projects/{id}/orders/{oid}/lines/{lid}/attachments", file, projectId, orderId, lineId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions truckUpload(String token, long projectId, long orderId, long deliveryId,
                                      MockMultipartFile file) throws Exception {
        return mvc.perform(upload("/projects/{id}/orders/{oid}/deliveries/{did}/attachments", file, projectId, orderId,
                deliveryId).header("Authorization", bearer(token)));
    }

    private ResultActions stageUpload(String token, long projectId, long stageId, MockMultipartFile file)
            throws Exception {
        return mvc.perform(upload("/projects/{id}/stages/{sid}/attachments", file, projectId, stageId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions milestoneUpload(String token, long projectId, long milestoneId, MockMultipartFile file)
            throws Exception {
        return mvc.perform(upload("/projects/{id}/milestones/{mid}/attachments", file, projectId, milestoneId)
                .header("Authorization", bearer(token)));
    }

    private static MockMultipartHttpServletRequestBuilder upload(String url, MockMultipartFile file, Object... ids) {
        return multipart(url, ids).file(file);
    }

    private ResultActions milestoneAction(String token, long projectId, long milestoneId, String action)
            throws Exception {
        return mvc.perform(post("/projects/{id}/milestones/{mid}/" + action, projectId, milestoneId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions download(String token, long projectId, long attachmentId) throws Exception {
        return mvc.perform(get("/projects/{id}/attachments/{aid}/file", projectId, attachmentId)
                .header("Authorization", bearer(token)));
    }

    private ResultActions remove(String token, long projectId, long attachmentId) throws Exception {
        return mvc.perform(delete("/projects/{id}/attachments/{aid}", projectId, attachmentId)
                .header("Authorization", bearer(token)));
    }

    private String config(String key) {
        return jdbc.queryForObject("SELECT config_value FROM app_config WHERE config_key = ?", String.class, key);
    }

    private void setConfig(String key, String value) {
        jdbc.update("UPDATE app_config SET config_value = ? WHERE config_key = ?", value, key);
    }
}
