package com.ct.attachment;

import com.ct.attachment.dto.AttachmentResponse;
import jakarta.validation.constraints.Positive;
import org.springframework.core.io.InputStreamResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;

/**
 * Photos and PDFs (roadmap F19). Uploads are multipart with one {@code file} part and go on the item
 * they prove; the item's own responses list its attachments. Files are served here, never from a
 * public URL, so project access is checked on every download.
 */
@RestController
@RequestMapping("/projects/{projectId}")
public class AttachmentController {

    private final AttachmentService attachmentService;

    public AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /** The dealer's bill (photo or PDF) on an order line. */
    @PostMapping(path = "/orders/{orderId}/lines/{lineId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY') or @access.can(#projectId, 'RESPOND_ORDER')")
    public AttachmentResponse addBill(@PathVariable @Positive Long projectId,
                                      @PathVariable @Positive Long orderId,
                                      @PathVariable @Positive Long lineId,
                                      @RequestPart("file") MultipartFile file) {
        return attachmentService.addBill(projectId, orderId, lineId, file);
    }

    /** Photo of one truck arriving (truck, bags, challan). */
    @PostMapping(path = "/orders/{orderId}/deliveries/{deliveryId}/attachments",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY') or @access.can(#projectId, 'RESPOND_ORDER')")
    public AttachmentResponse addToDelivery(@PathVariable @Positive Long projectId,
                                            @PathVariable @Positive Long orderId,
                                            @PathVariable @Positive Long deliveryId,
                                            @RequestPart("file") MultipartFile file) {
        return attachmentService.addToDelivery(projectId, orderId, deliveryId, file);
    }

    /** Photo of a stage's work; OWNER, the stage's role or its sign-off role. */
    @PostMapping(path = "/stages/{stageId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'UPDATE_STAGE') or @access.can(#projectId, 'SIGN_OFF')")
    public AttachmentResponse addToStage(@PathVariable @Positive Long projectId,
                                         @PathVariable @Positive Long stageId,
                                         @RequestPart("file") MultipartFile file) {
        return attachmentService.addToStage(projectId, stageId, file);
    }

    /** Proof of work for a payment request; the milestone's payee only. */
    @PostMapping(path = "/milestones/{milestoneId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'REQUEST_MILESTONE')")
    public AttachmentResponse addToMilestone(@PathVariable @Positive Long projectId,
                                             @PathVariable @Positive Long milestoneId,
                                             @RequestPart("file") MultipartFile file) {
        return attachmentService.addToMilestone(projectId, milestoneId, file);
    }

    /** Site photo for a day's log; the day must be logged first and still be open. */
    @PostMapping(path = "/daily-logs/{date}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'LOG_WORK')")
    public AttachmentResponse addToDailyLog(@PathVariable @Positive Long projectId,
                                            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                            @RequestPart("file") MultipartFile file) {
        return attachmentService.addToDailyLog(projectId, date, file);
    }

    /**
     * The file itself, shown inline. Files never change, so the browser may keep it for a day
     * (private cache only).
     */
    @GetMapping("/attachments/{attachmentId}/file")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT') or @access.can(#projectId, 'VIEW_ORDERS')")
    public ResponseEntity<InputStreamResource> file(@PathVariable @Positive Long projectId,
                                                    @PathVariable @Positive Long attachmentId) {
        AttachmentService.Download download = attachmentService.open(projectId, attachmentId);
        Attachment a = download.attachment();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(a.getContentType()))
                .contentLength(a.getSizeBytes())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .header("Content-Disposition", ContentDisposition.inline()
                        .filename(a.getFileName(), StandardCharsets.UTF_8).build().toString())
                .body(new InputStreamResource(download.content()));
    }

    /** Uploader only, while the item is still open. */
    @DeleteMapping("/attachments/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT') or @access.can(#projectId, 'VIEW_ORDERS')")
    public void remove(@PathVariable @Positive Long projectId, @PathVariable @Positive Long attachmentId) {
        attachmentService.remove(projectId, attachmentId);
    }
}
