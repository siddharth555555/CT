package com.ct.audit;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One entry in a project's history (roadmap F05): who did what to which record, and when. Who and when
 * are the tracking fields ({@code created_by}, {@code created_at}). Rows are only ever added, never
 * changed or deleted, so a correction shows as a new entry next to the original.
 */
@Entity
@Table(name = "audit_event")
public class AuditEvent extends BaseEntity {

    /** Null for things that belong to no project: supplier pages and CT admin actions. */
    @Column(name = "project_id", updatable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target", nullable = false, updatable = false, length = 20)
    private AuditTarget target;

    @Column(name = "target_id", nullable = false, updatable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, updatable = false, length = 20)
    private AuditAction action;

    /** Short plain-text detail, e.g. "quantity 50 -> 45"; null when the action says it all. */
    @Column(name = "detail", updatable = false, length = 500)
    private String detail;

    protected AuditEvent() {
        // for JPA
    }

    AuditEvent(Long projectId, AuditTarget target, Long targetId, AuditAction action, String detail) {
        this.projectId = projectId;
        this.target = target;
        this.targetId = targetId;
        this.action = action;
        this.detail = detail;
    }

    public Long getProjectId() {
        return projectId;
    }

    public AuditTarget getTarget() {
        return target;
    }

    public Long getTargetId() {
        return targetId;
    }

    public AuditAction getAction() {
        return action;
    }

    public String getDetail() {
        return detail;
    }
}
