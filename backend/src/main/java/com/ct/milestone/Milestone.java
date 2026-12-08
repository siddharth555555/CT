package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import com.ct.project.Project;
import com.ct.stage.ProjectStage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A payment checkpoint agreed with the contractor, e.g. "Plinth beam cast" for 2,00,000.
 * Optionally tied to a stage. Each state change records who and when.
 */
@Entity
@Table(name = "milestone")
public class Milestone extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_id")
    private ProjectStage stage;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    /** In rupees. */
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MilestoneStatus status = MilestoneStatus.PENDING;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    protected Milestone() {
        // for JPA
    }

    public Milestone(Project project, ProjectStage stage, String title, BigDecimal amount) {
        this.project = project;
        this.stage = stage;
        this.title = title;
        this.amount = amount;
    }

    /** Contractor asks for payment. Allowed from PENDING or REJECTED; clears the last decision. */
    public void request(Long userId) {
        requireStatus(MilestoneStatus.PENDING, MilestoneStatus.REJECTED);
        status = MilestoneStatus.REQUESTED;
        requestedBy = userId;
        requestedAt = Instant.now();
        decidedBy = null;
        decidedAt = null;
        decisionNote = null;
    }

    /** Owner approves. Allowed from REQUESTED, or straight from PENDING if the contractor isn't on the app. */
    public void approve(Long userId) {
        requireStatus(MilestoneStatus.PENDING, MilestoneStatus.REQUESTED);
        decide(MilestoneStatus.APPROVED, userId, null);
    }

    /** Owner rejects a request, optionally saying why. */
    public void reject(Long userId, String note) {
        requireStatus(MilestoneStatus.REQUESTED);
        decide(MilestoneStatus.REJECTED, userId, note);
    }

    private void decide(MilestoneStatus result, Long userId, String note) {
        status = result;
        decidedBy = userId;
        decidedAt = Instant.now();
        decisionNote = note;
    }

    private void requireStatus(MilestoneStatus... allowed) {
        for (MilestoneStatus s : allowed) {
            if (status == s) {
                return;
            }
        }
        throw new ApiException(ErrorCode.INVALID_MILESTONE_STATE);
    }

    public Project getProject() {
        return project;
    }

    public ProjectStage getStage() {
        return stage;
    }

    public String getTitle() {
        return title;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public MilestoneStatus getStatus() {
        return status;
    }

    public Long getRequestedBy() {
        return requestedBy;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Long getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionNote() {
        return decisionNote;
    }
}
