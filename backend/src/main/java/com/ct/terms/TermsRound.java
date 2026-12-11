package com.ct.terms;

import com.ct.agreement.Agreement;
import com.ct.common.BaseEntity;
import com.ct.milestone.Milestone;
import com.ct.stage.ProjectStage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * One round of a negotiation, kept for history: what was proposed (title, amount, stage, terms text)
 * and a note on what changed. Belongs to exactly one milestone or one agreement. The person who sent
 * it is {@code createdBy}. Rounds are never changed once written.
 */
@Entity
@Table(name = "terms_round")
public class TermsRound extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "milestone_id")
    private Milestone milestone;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agreement_id")
    private Agreement agreement;

    @Column(name = "round_no", nullable = false)
    private int roundNo;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "amount", precision = 14, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_id")
    private ProjectStage stage;

    @Column(name = "terms", length = 10000)
    private String terms;

    @Column(name = "note", length = 500)
    private String note;

    protected TermsRound() {
        // for JPA
    }

    /** Snapshot of a milestone's current round. */
    public static TermsRound of(Milestone m, String note) {
        TermsRound r = new TermsRound();
        r.milestone = m;
        r.fill(m.getRoundNo(), m.getTitle(), m.getAmount(), m.getStage(), m.getTerms(), note);
        return r;
    }

    /** Snapshot of an agreement's current round. */
    public static TermsRound of(Agreement a, String note) {
        TermsRound r = new TermsRound();
        r.agreement = a;
        r.fill(a.getRoundNo(), a.getTitle(), a.getAmount(), null, a.getTerms(), note);
        return r;
    }

    private void fill(int round, String roundTitle, BigDecimal roundAmount, ProjectStage roundStage,
                      String roundTerms, String roundNote) {
        this.roundNo = round;
        this.title = roundTitle;
        this.amount = roundAmount;
        this.stage = roundStage;
        this.terms = roundTerms;
        this.note = roundNote;
    }

    public int getRoundNo() {
        return roundNo;
    }

    public String getTitle() {
        return title;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public ProjectStage getStage() {
        return stage;
    }

    public String getTerms() {
        return terms;
    }

    public String getNote() {
        return note;
    }
}
