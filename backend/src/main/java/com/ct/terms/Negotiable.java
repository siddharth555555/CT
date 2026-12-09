package com.ct.terms;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import com.ct.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;

/**
 * Terms negotiated in rounds between the owner side and one party (the payee of a milestone, the
 * other side of an agreement). Round 1 is the proposal; while it waits for an answer the other side
 * accepts (final, locked), declines, or sends back changes as the next round; the side that sent the
 * current round may withdraw it. Who may do what is checked in {@link TermsSides}.
 *
 * <p>Subclasses keep their own status and say what "waiting for an answer", "agreed", "declined" and
 * "withdrawn" mean for them.
 */
@MappedSuperclass
public abstract class Negotiable extends BaseEntity {

    /** Free text: scope, specs, conditions. */
    @Column(name = "terms", length = 10000)
    private String terms;

    @Column(name = "round_no", nullable = false)
    private int roundNo = 1;

    /** Who sent the current round. */
    @Column(name = "proposed_by")
    private Long proposedBy;

    @Column(name = "agreed_by")
    private Long agreedBy;

    @Column(name = "agreed_at")
    private Instant agreedAt;

    /** Who declined, withdrew (or, for milestones, approved or rejected payment), when and why. */
    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    protected Negotiable() {
        // for JPA
    }

    protected Negotiable(String terms, Long proposedBy) {
        this.terms = terms;
        this.proposedBy = proposedBy;
    }

    /** The non-owner side. */
    public abstract AppUser party();

    /** True while the current round waits for the other side's answer. */
    public abstract boolean isAwaitingAnswer();

    protected abstract void markAgreed();

    protected abstract void markDeclined();

    protected abstract void markWithdrawn();

    /** The error for an action the current state doesn't allow. */
    protected abstract ErrorCode invalidState();

    /** The other side sends back changed terms; it becomes the next round and the turn passes. */
    protected void nextRound(String newTerms, Long userId) {
        requireAwaitingAnswer();
        terms = newTerms;
        roundNo++;
        proposedBy = userId;
        clearDecision();
    }

    /** The other side accepts the current round: the terms are final. */
    public void accept(Long userId) {
        requireAwaitingAnswer();
        markAgreed();
        agreedBy = userId;
        agreedAt = Instant.now();
    }

    /** The other side turns the terms down, optionally saying why. Ends the negotiation. */
    public void decline(Long userId, String note) {
        requireAwaitingAnswer();
        markDeclined();
        decide(userId, note);
    }

    /** The side that sent the current round takes it back. Ends the negotiation. */
    public void withdraw(Long userId, String note) {
        requireAwaitingAnswer();
        markWithdrawn();
        decide(userId, note);
    }

    /** Whether the party (rather than the owner side) sent the current round. */
    public boolean isProposedByParty() {
        return party() != null && party().getId().equals(proposedBy);
    }

    protected void decide(Long userId, String note) {
        decidedBy = userId;
        decidedAt = Instant.now();
        decisionNote = note;
    }

    protected void clearDecision() {
        decidedBy = null;
        decidedAt = null;
        decisionNote = null;
    }

    protected void requireAwaitingAnswer() {
        if (!isAwaitingAnswer()) {
            throw new ApiException(invalidState());
        }
    }

    public String getTerms() {
        return terms;
    }

    public int getRoundNo() {
        return roundNo;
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
