package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import com.ct.project.Project;
import com.ct.stage.ProjectStage;
import com.ct.stage.StageStatus;
import com.ct.user.AppUser;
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
 * A payment term agreed between the owner and one service provider (the payee: contractor, architect,
 * engineer...), e.g. "Plinth beam cast" for 2,00,000, optionally tied to a stage. Nothing is created
 * automatically: one side proposes, the other accepts. Every step records who and when.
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

    /** Who gets paid. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payee_id")
    private AppUser payee;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    /** In rupees. */
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MilestoneStatus status = MilestoneStatus.PROPOSED;

    @Column(name = "proposed_by")
    private Long proposedBy;

    @Column(name = "agreed_by")
    private Long agreedBy;

    @Column(name = "agreed_at")
    private Instant agreedAt;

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

    public Milestone(Project project, ProjectStage stage, AppUser payee, String title, BigDecimal amount,
                     Long proposedBy) {
        this.project = project;
        this.stage = stage;
        this.payee = payee;
        this.title = title;
        this.amount = amount;
        this.proposedBy = proposedBy;
    }

    /** Changes the terms. Not once payment was requested; the result needs agreeing again. */
    public void revise(ProjectStage stage, AppUser payee, String title, BigDecimal amount, Long userId) {
        requireStatus(MilestoneStatus.PROPOSED, MilestoneStatus.AGREED, MilestoneStatus.DECLINED);
        this.stage = stage;
        this.payee = payee;
        this.title = title;
        this.amount = amount;
        status = MilestoneStatus.PROPOSED;
        proposedBy = userId;
        agreedBy = null;
        agreedAt = null;
        clearDecision();
    }

    /** The other side agrees to the proposed terms. */
    public void accept(Long userId) {
        requireStatus(MilestoneStatus.PROPOSED);
        status = MilestoneStatus.AGREED;
        agreedBy = userId;
        agreedAt = Instant.now();
    }

    /** The other side turns the proposal down, optionally saying why. */
    public void decline(Long userId, String note) {
        requireStatus(MilestoneStatus.PROPOSED);
        decide(MilestoneStatus.DECLINED, userId, note);
    }

    /**
     * Payee asks for payment. From AGREED, or again after a rejection.
     *
     * @throws ApiException STAGE_NOT_DONE if tied to a stage that isn't DONE
     */
    public void request(Long userId) {
        requireStatus(MilestoneStatus.AGREED, MilestoneStatus.REJECTED);
        if (stage != null && stage.getStatus() != StageStatus.DONE) {
            throw new ApiException(ErrorCode.STAGE_NOT_DONE);
        }
        status = MilestoneStatus.REQUESTED;
        requestedBy = userId;
        requestedAt = Instant.now();
        clearDecision();
    }

    /** Owner approves the request, or approves an agreed milestone directly. */
    public void approve(Long userId) {
        requireStatus(MilestoneStatus.AGREED, MilestoneStatus.REQUESTED);
        decide(MilestoneStatus.APPROVED, userId, null);
    }

    /** Owner rejects a payment request, optionally saying why. */
    public void reject(Long userId, String note) {
        requireStatus(MilestoneStatus.REQUESTED);
        decide(MilestoneStatus.REJECTED, userId, note);
    }

    /** Payments are allowed once both sides agreed. */
    public boolean isPayable() {
        return status != MilestoneStatus.PROPOSED && status != MilestoneStatus.DECLINED;
    }

    /** Whether the payee (rather than the owner side) made the current proposal. */
    public boolean isProposedByPayee() {
        return payee != null && payee.getId().equals(proposedBy);
    }

    private void decide(MilestoneStatus result, Long userId, String note) {
        status = result;
        decidedBy = userId;
        decidedAt = Instant.now();
        decisionNote = note;
    }

    private void clearDecision() {
        decidedBy = null;
        decidedAt = null;
        decisionNote = null;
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

    public AppUser getPayee() {
        return payee;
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

    public Long getProposedBy() {
        return proposedBy;
    }

    public Long getAgreedBy() {
        return agreedBy;
    }

    public Instant getAgreedAt() {
        return agreedAt;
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
