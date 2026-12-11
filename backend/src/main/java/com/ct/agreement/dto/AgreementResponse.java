package com.ct.agreement.dto;

import com.ct.agreement.Agreement;
import com.ct.agreement.AgreementStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** An agreement as it stands now: its current round and who acts next. */
public record AgreementResponse(Long id, String title, Long partyUserId, String partyName, String terms,
                                BigDecimal amount, AgreementStatus status, int roundNo, Long proposedBy,
                                Long agreedBy, Instant agreedAt, Long decidedBy, Instant decidedAt,
                                String decisionNote, Instant createdAt, Instant updatedAt) {

    public static AgreementResponse from(Agreement a) {
        return new AgreementResponse(a.getId(), a.getTitle(), a.party().getId(), a.party().getName(), a.getTerms(),
                a.getAmount(), a.getStatus(), a.getRoundNo(), a.getProposedBy(), a.getAgreedBy(), a.getAgreedAt(),
                a.getDecidedBy(), a.getDecidedAt(), a.getDecisionNote(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
