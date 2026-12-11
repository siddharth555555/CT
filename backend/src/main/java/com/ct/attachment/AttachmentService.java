package com.ct.attachment;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.attachment.dto.AttachmentResponse;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.config.ConfigService;
import com.ct.dailylog.DailyLog;
import com.ct.dailylog.DailyLogRepository;
import com.ct.dailylog.DailyLogService;
import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneRepository;
import com.ct.milestone.MilestoneStatus;
import com.ct.order.Delivery;
import com.ct.order.DeliveryStatus;
import com.ct.order.OrderService;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.stage.ProjectStage;
import com.ct.stage.ProjectStageRepository;
import com.ct.stage.StageStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Photos and PDFs as proof (roadmap F19): on a truck (delivery), a bill (order line), a stage's work, or a
 * milestone payment request; and site photos on a day's log (F18).
 *
 * <p>Rules:
 * <ul>
 *   <li>Who adds: bills (order line) and truck photos (delivery) follow order visibility (a supplier only on their own orders); a stage
 *       takes files from the OWNER, the stage's own role or its sign-off role; a milestone only from
 *       its payee; a daily log from anyone with LOG_WORK. Everyone else gets ACCESS_DENIED.</li>
 *   <li>The type is read from the file's bytes (JPEG, PNG, WebP, PDF, as allowed by
 *       {@code attachment.types}); the name and the browser's content type are not trusted.</li>
 *   <li>Size and count limits come from {@code attachment.max-mb} and {@code attachment.max-per-item}.</li>
 *   <li>Files lock (ATTACHMENT_LOCKED) once the item is settled: a confirmed delivery, a cancelled or
 *       rejected order, a DONE stage, an approved (or never agreed) milestone, a day past the daily log's
 *       edit window.</li>
 *   <li>Only the uploader removes a file, under the same lock. Removal hides the row; the file stays.
 *       Removing the newest version of a vault document makes the version before it the latest again.</li>
 *   <li>Vault documents ({@link DocumentService}) never lock; an ONLY_ME document is "not found" for
 *       everyone but its uploader.</li>
 * </ul>
 */
@Service
public class AttachmentService {

    /** Storage key extension per type; covers {@link ConfigService#KNOWN_FILE_TYPES} (tested). */
    static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp", "application/pdf", ".pdf");
    private static final Set<OrderStatus> CLOSED_ORDERS = EnumSet.of(OrderStatus.REJECTED, OrderStatus.CANCELLED);
    private static final Set<MilestoneStatus> REQUESTABLE =
            EnumSet.of(MilestoneStatus.AGREED, MilestoneStatus.REQUESTED, MilestoneStatus.REJECTED);
    private static final int MAX_NAME = 200;

    private final AttachmentRepository attachments;
    private final FileStorage storage;
    private final ConfigService configService;
    private final OrderService orderService;
    private final ProjectStageRepository stages;
    private final MilestoneRepository milestones;
    private final ProjectAccess access;
    private final DailyLogRepository dailyLogs;
    private final DailyLogService dailyLogService;
    private final AuditLog audit;

    public AttachmentService(AttachmentRepository attachments, FileStorage storage, ConfigService configService,
                             OrderService orderService, ProjectStageRepository stages,
                             MilestoneRepository milestones, ProjectAccess access,
                             DailyLogRepository dailyLogs, DailyLogService dailyLogService, AuditLog audit) {
        this.audit = audit;
        this.attachments = attachments;
        this.storage = storage;
        this.configService = configService;
        this.orderService = orderService;
        this.stages = stages;
        this.milestones = milestones;
        this.access = access;
        this.dailyLogs = dailyLogs;
        this.dailyLogService = dailyLogService;
    }

    /**
     * Attaches the dealer's bill (photo or PDF) to an order line.
     *
     * @throws ApiException ORDER_NOT_FOUND for another supplier's order; ATTACHMENT_LOCKED once the order is
     *                      turned down or cancelled
     */
    @Transactional
    public AttachmentResponse addBill(Long projectId, Long orderId, Long lineId, MultipartFile file) {
        PurchaseOrder order = orderService.requireRates(projectId, orderService.visibleOrder(projectId, orderId));
        order.line(lineId);
        requireOpen(order);
        requireRoom(attachments.countByOrderLineIdAndRemovedAtIsNull(lineId));
        return store(projectId, AttachmentPurpose.BILL, lineId, file);
    }

    /**
     * Attaches a photo of one truck arriving.
     *
     * @throws ApiException ORDER_NOT_FOUND for another supplier's order; DELIVERY_NOT_FOUND;
     *                      ATTACHMENT_LOCKED once the site confirmed that truck
     */
    @Transactional
    public AttachmentResponse addToDelivery(Long projectId, Long orderId, Long deliveryId, MultipartFile file) {
        PurchaseOrder order = orderService.visibleOrder(projectId, orderId);
        requireOpen(order, order.delivery(deliveryId));
        requireRoom(attachments.countByDeliveryIdAndRemovedAtIsNull(deliveryId));
        return store(projectId, AttachmentPurpose.DELIVERY, deliveryId, file);
    }

    /**
     * Attaches a photo of a stage's work, e.g. reinforcement for the engineer before a pour.
     *
     * @throws ApiException ACCESS_DENIED unless OWNER, the stage's role or its sign-off role;
     *                      ATTACHMENT_LOCKED once the stage is DONE
     */
    @Transactional
    public AttachmentResponse addToStage(Long projectId, Long stageId, MultipartFile file) {
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        Role role = access.roleOf(projectId);
        if (role != Role.OWNER && role != stage.getRole() && role != stage.getSignoffRole()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        requireOpen(stage);
        requireRoom(attachments.countByStageIdAndRemovedAtIsNull(stageId));
        return store(projectId, AttachmentPurpose.SIGN_OFF, stageId, file);
    }

    /**
     * Attaches proof of work to a milestone payment request.
     *
     * @throws ApiException ACCESS_DENIED unless the payee; ATTACHMENT_LOCKED unless the milestone is
     *                      AGREED, REQUESTED or REJECTED
     */
    @Transactional
    public AttachmentResponse addToMilestone(Long projectId, Long milestoneId, MultipartFile file) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        if (!milestone.getPayee().getId().equals(CurrentUser.id())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        requireOpen(milestone);
        requireRoom(attachments.countByMilestoneIdAndRemovedAtIsNull(milestoneId));
        return store(projectId, AttachmentPurpose.PAYMENT_REQUEST, milestoneId, file);
    }

    /**
     * Attaches a site photo to a day's log. The log must exist (save the day first) and still be open.
     *
     * @throws ApiException DAILY_LOG_NOT_FOUND if nothing was logged that day; ATTACHMENT_LOCKED once
     *                      the day is past the edit window (config daily-log.edit-days)
     */
    @Transactional
    public AttachmentResponse addToDailyLog(Long projectId, LocalDate date, MultipartFile file) {
        DailyLog log = dailyLogs.getOrThrow(projectId, date);
        requireOpen(log);
        requireRoom(attachments.countByDailyLogIdAndRemovedAtIsNull(log.getId()));
        return store(projectId, AttachmentPurpose.DAILY_LOG, log.getId(), file);
    }

    /**
     * Opens a file for download, if the caller may see the item it's on: orders need VIEW_ORDERS (and a
     * supplier only their own), stages, milestones, days and vault documents VIEW_PROJECT.
     *
     * @throws ApiException ATTACHMENT_NOT_FOUND if missing, removed, in another project, or a document
     *                      only its uploader may see
     */
    @Transactional(readOnly = true)
    public Download open(Long projectId, Long attachmentId) {
        Attachment attachment = visible(projectId, attachmentId);
        return new Download(attachment, storage.open(attachment.getStorageKey()));
    }

    /**
     * Removes a file. Only its uploader may, and only while the item is still open (same lock as adding).
     *
     * @throws ApiException ACCESS_DENIED if not the uploader; ATTACHMENT_LOCKED once the item is settled
     */
    @Transactional
    public void remove(Long projectId, Long attachmentId) {
        Attachment attachment = visible(projectId, attachmentId);
        if (!CurrentUser.id().equals(attachment.getCreatedBy())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        switch (attachment.getPurpose()) {
            case DELIVERY -> {
                PurchaseOrder order = orderService.visibleOrderOfDelivery(projectId, attachment.getDeliveryId());
                requireOpen(order, order.delivery(attachment.getDeliveryId()));
            }
            case BILL -> {
                requireOpen(orderService.requireRates(projectId,
                        orderService.visibleOrderOfLine(projectId, attachment.getOrderLineId())));
            }
            case SIGN_OFF -> requireOpen(stages.getOrThrow(attachment.getStageId(), projectId));
            case PAYMENT_REQUEST -> requireOpen(milestones.getOrThrow(attachment.getMilestoneId(), projectId));
            case DAILY_LOG -> requireOpen(dailyLogs.getOrThrow(attachment.getDailyLogId()));
            case DOCUMENT -> {
                if (attachment.getReplacesId() != null && attachment.isLatest()) {
                    attachments.findById(attachment.getReplacesId()).ifPresent(Attachment::markLatest);
                }
            }
        }
        attachment.remove();
        audit.record(projectId, AuditTarget.ATTACHMENT, attachmentId, AuditAction.REMOVED, describe(attachment));
        attachments.flush();
    }

    private Attachment visible(Long projectId, Long attachmentId) {
        Attachment attachment = attachments.getOrThrow(attachmentId, projectId);
        if (attachment.getOrderLineId() != null || attachment.getDeliveryId() != null) {
            if (!access.has(projectId, Permission.VIEW_ORDERS)) {
                throw new ApiException(ErrorCode.ACCESS_DENIED);
            }
            if (attachment.getDeliveryId() != null) {
                orderService.visibleOrderOfDelivery(projectId, attachment.getDeliveryId());
            } else {
                orderService.requireRates(projectId, orderService.visibleOrderOfLine(projectId, attachment.getOrderLineId()));
            }
        } else if (!access.has(projectId, Permission.VIEW_PROJECT)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        } else if (!attachment.visibleTo(CurrentUser.id())) {
            throw new ApiException(ErrorCode.ATTACHMENT_NOT_FOUND);
        }
        return attachment;
    }

    /** Bills stay open until the order is turned down or cancelled. */
    private static void requireOpen(PurchaseOrder order) {
        if (CLOSED_ORDERS.contains(order.getStatus())) {
            throw new ApiException(ErrorCode.ATTACHMENT_LOCKED);
        }
    }

    /** A truck's photos also lock once the site confirms it. */
    private static void requireOpen(PurchaseOrder order, Delivery delivery) {
        requireOpen(order);
        if (delivery.getStatus() == DeliveryStatus.CONFIRMED) {
            throw new ApiException(ErrorCode.ATTACHMENT_LOCKED);
        }
    }

    private static void requireOpen(ProjectStage stage) {
        if (stage.getStatus() == StageStatus.DONE || stage.getStatus() == StageStatus.SKIPPED) {
            throw new ApiException(ErrorCode.ATTACHMENT_LOCKED);
        }
    }

    private static void requireOpen(Milestone milestone) {
        if (!REQUESTABLE.contains(milestone.getStatus())) {
            throw new ApiException(ErrorCode.ATTACHMENT_LOCKED);
        }
    }

    private void requireOpen(DailyLog log) {
        if (!dailyLogService.isEditable(log.getLogDate())) {
            throw new ApiException(ErrorCode.ATTACHMENT_LOCKED);
        }
    }

    private void requireRoom(long current) {
        if (current >= configService.attachmentMaxPerItem()) {
            throw new ApiException(ErrorCode.TOO_MANY_ATTACHMENTS);
        }
    }

    /** Checks the file, writes it to storage, then records it. */
    private AttachmentResponse store(Long projectId, AttachmentPurpose purpose, Long targetId, MultipartFile file) {
        StoredFile stored = write(projectId, file, configService.attachmentMaxBytes());
        Attachment saved = attachments.saveAndFlush(new Attachment(projectId, purpose, targetId,
                stored.name(), stored.type(), stored.size(), stored.key()));
        audit.record(projectId, AuditTarget.ATTACHMENT, saved.getId(), AuditAction.ADDED, describe(saved));
        return AttachmentResponse.from(saved);
    }

    /**
     * Checks an upload (present, at most {@code maxBytes}, an allowed type by its bytes) and writes it to
     * storage under a new key. Shared with the document vault, which has its own size limit.
     *
     * @throws ApiException FILE_REQUIRED, FILE_TOO_LARGE or INVALID_FILE_TYPE
     */
    StoredFile write(Long projectId, MultipartFile file, long maxBytes) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.FILE_REQUIRED);
        }
        if (file.getSize() > maxBytes) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
        String type = typeOf(bytes);
        if (type == null || !configService.attachmentTypes().contains(type)) {
            throw new ApiException(ErrorCode.INVALID_FILE_TYPE);
        }
        String key = "projects/" + projectId + "/" + UUID.randomUUID() + EXTENSIONS.get(type);
        storage.put(key, bytes, type);
        return new StoredFile(key, cleanName(file.getOriginalFilename(), type), type, bytes.length);
    }

    /**
     * "DELIVERY photo.jpg on delivery 12", for the audit detail. A document only-for-its-uploader says just
     * that, so the history (which the owner reads) doesn't show what it is.
     */
    static String describe(Attachment a) {
        if (a.getPurpose() == AttachmentPurpose.DOCUMENT) {
            return a.getVisibility() == DocumentVisibility.ONLY_ME ? "private document"
                    : "DOCUMENT " + a.getTitle() + " (" + a.getCategory() + ", v" + a.getRevision() + ") "
                    + a.getFileName();
        }
        String on = switch (a.getPurpose()) {
            case DELIVERY -> "delivery " + a.getDeliveryId();
            case BILL -> "order line " + a.getOrderLineId();
            case SIGN_OFF -> "stage " + a.getStageId();
            case PAYMENT_REQUEST -> "milestone " + a.getMilestoneId();
            case DAILY_LOG -> "daily log " + a.getDailyLogId();
            case DOCUMENT -> "the site";
        };
        return a.getPurpose() + " " + a.getFileName() + " on " + on;
    }

    /** The file type from its first bytes, or null if it's none we know. */
    static String typeOf(byte[] b) {
        if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (startsWith(b, 0, 'R', 'I', 'F', 'F') && startsWith(b, 8, 'W', 'E', 'B', 'P')) {
            return "image/webp";
        }
        if (startsWith(b, 0, '%', 'P', 'D', 'F', '-')) {
            return "application/pdf";
        }
        return null;
    }

    private static boolean startsWith(byte[] bytes, int offset, int... expected) {
        if (bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((bytes[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    /** The name as shown to people: no folders or control characters, at most 200 characters. */
    static String cleanName(String original, String type) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.codePoints().filter(c -> !Character.isISOControl(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().trim();
        if (name.isEmpty()) {
            name = "file" + EXTENSIONS.get(type);
        }
        return name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name;
    }

    /** A file to send back: its record and an open stream the caller must close. */
    public record Download(Attachment attachment, InputStream content) {
    }
}
