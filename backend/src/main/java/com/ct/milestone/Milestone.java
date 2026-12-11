package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.project.Project;
import com.ct.stage.ProjectStage;
import com.ct.stage.StageStatus;
import com.ct.terms.Negotiable;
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
 * A payment term between the owner and one service provider (the payee: contractor, architect,
 * engineer...), e.g. "Plinth beam cast" for 2,00,000, optionally tied to a stage, with free-text terms.
 * Nothing is created automatically. The terms are negotiated in rounds ({@link Negotiable}) and are
 * locked once the other side accepts; after that the payee asks for payment and the owner decides.
 */
@Entity
@Table(name = "milestone")
public class Milestone extends Negotiable {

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

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "requested_at")
    private Instant requestedAt;

    protected Milestone() {
        // for JPA
    }

    public Milestone(Project project, ProjectStage stage, AppUser payee, String title, BigDecimal amount,
                     String terms, Long proposedBy) {
        super(terms, proposedBy);
        this.project = project;
        this.stage = stage;
        this.payee = payee;
        this.title = title;
        this.amount = amount;
    }

    /** The other side sends back changed terms as the next round. The payee can't change. */
    public void counter(ProjectStage newStage, String newTitle, BigDecimal newAmount, String newTerms, Long userId) {
        nextRound(newTerms, userId);
        this.stage = newStage;
        this.title = newTitle;
        this.amount = newAmount;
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
        status = MilestoneStatus.APPROVED;
        decide(userId, null);
    }

    /** Owner rejects a payment request, optionally saying why. */
    public void reject(Long userId, String note) {
        requireStatus(MilestoneStatus.REQUESTED);
        status = MilestoneStatus.REJECTED;
        decide(userId, note);
    }

    /** Payments are allowed once both sides agreed. */
    public boolean isPayable() {
        return status != MilestoneStatus.PROPOSED && status != MilestoneStatus.DECLINED
                && status != MilestoneStatus.WITHDRAWN;
    }

    @Override
    public AppUser party() {
        return payee;
    }

    @Override
    public boolean isAwaitingAnswer() {
        return status == MilestoneStatus.PROPOSED;
    }

    @Override
    protected void markAgreed() {
        status = MilestoneStatus.AGREED;
    }

    @Override
    protected void markDeclined() {
        status = MilestoneStatus.DECLINED;
    }

    @Override
    protected void markWithdrawn() {
        status = MilestoneStatus.WITHDRAWN;
    }

    @Override
    protected ErrorCode invalidState() {
        return ErrorCode.INVALID_MILESTONE_STATE;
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

    public Long getRequestedBy() {
        return requestedBy;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }
}
