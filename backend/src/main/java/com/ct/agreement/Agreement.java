package com.ct.agreement;

import com.ct.common.ErrorCode;
import com.ct.project.Project;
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

/**
 * A contract between the owner side and one service provider (the party), e.g. "Civil work,
 * labour and material": scope, specs, timeline and clauses as text, with an optional total value.
 * Negotiated in rounds like a milestone ({@link Negotiable}); final and locked once accepted.
 */
@Entity
@Table(name = "agreement")
public class Agreement extends Negotiable {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private AppUser partyUser;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    /** Optional total value in rupees. */
    @Column(name = "amount", precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AgreementStatus status = AgreementStatus.PROPOSED;

    protected Agreement() {
        // for JPA
    }

    public Agreement(Project project, AppUser party, String title, String terms, BigDecimal amount, Long proposedBy) {
        super(terms, proposedBy);
        this.project = project;
        this.partyUser = party;
        this.title = title;
        this.amount = amount;
    }

    /** The other side sends back changed terms as the next round. The party can't change. */
    public void counter(String newTitle, String newTerms, BigDecimal newAmount, Long userId) {
        nextRound(newTerms, userId);
        this.title = newTitle;
        this.amount = newAmount;
    }

    @Override
    public AppUser party() {
        return partyUser;
    }

    @Override
    public boolean isAwaitingAnswer() {
        return status == AgreementStatus.PROPOSED;
    }

    @Override
    protected void markAgreed() {
        status = AgreementStatus.AGREED;
    }

    @Override
    protected void markDeclined() {
        status = AgreementStatus.DECLINED;
    }

    @Override
    protected void markWithdrawn() {
        status = AgreementStatus.WITHDRAWN;
    }

    @Override
    protected ErrorCode invalidState() {
        return ErrorCode.INVALID_AGREEMENT_STATE;
    }

    public Project getProject() {
        return project;
    }

    public String getTitle() {
        return title;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public AgreementStatus getStatus() {
        return status;
    }
}
