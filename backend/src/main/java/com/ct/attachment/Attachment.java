package com.ct.attachment;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A photo or PDF attached to an order line, a stage, a milestone or a daily log. The bytes live in {@link FileStorage}
 * under {@link #storageKey}; this row records who attached what to which item.
 *
 * <p>Targets are kept as plain ids (foreign keys in the DB): attachments are always read by target, so
 * no entity navigation is needed. Rows are never deleted; {@link #remove()} hides them.
 */
@Entity
@Table(name = "attachment")
public class Attachment extends BaseEntity {

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, updatable = false, length = 20)
    private AttachmentPurpose purpose;

    @Column(name = "order_line_id", updatable = false)
    private Long orderLineId;

    @Column(name = "delivery_id", updatable = false)
    private Long deliveryId;

    @Column(name = "stage_id", updatable = false)
    private Long stageId;

    @Column(name = "milestone_id", updatable = false)
    private Long milestoneId;

    @Column(name = "daily_log_id", updatable = false)
    private Long dailyLogId;

    @Column(name = "file_name", nullable = false, updatable = false, length = 200)
    private String fileName;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, updatable = false, length = 300)
    private String storageKey;

    @Column(name = "removed_at")
    private Instant removedAt;

    protected Attachment() {
        // for JPA
    }

    /** @param targetId the order line, stage, milestone or daily log id, as the purpose requires */
    Attachment(Long projectId, AttachmentPurpose purpose, Long targetId, String fileName, String contentType,
               long sizeBytes, String storageKey) {
        this.projectId = projectId;
        this.purpose = purpose;
        switch (purpose) {
            case DELIVERY -> this.deliveryId = targetId;
            case BILL -> this.orderLineId = targetId;
            case SIGN_OFF -> this.stageId = targetId;
            case PAYMENT_REQUEST -> this.milestoneId = targetId;
            case DAILY_LOG -> this.dailyLogId = targetId;
        }
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.storageKey = storageKey;
    }

    /** Hides the attachment; the file stays in storage for the record. */
    void remove() {
        removedAt = Instant.now();
    }

    public boolean isActive() {
        return removedAt == null;
    }

    public Long getProjectId() {
        return projectId;
    }

    public AttachmentPurpose getPurpose() {
        return purpose;
    }

    public Long getOrderLineId() {
        return orderLineId;
    }

    public Long getDeliveryId() {
        return deliveryId;
    }

    public Long getStageId() {
        return stageId;
    }

    public Long getMilestoneId() {
        return milestoneId;
    }

    public Long getDailyLogId() {
        return dailyLogId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getStorageKey() {
        return storageKey;
    }
}
