package com.ct.terms.dto;

import com.ct.terms.TermsRound;

import java.math.BigDecimal;
import java.time.Instant;

/** One round of a negotiation, as sent. {@code proposedBy} is the user who sent it. */
public record TermsRoundResponse(Long id, int roundNo, Long proposedBy, String title, BigDecimal amount,
                                 Long stageId, String stageCode, Integer stageFloor, String stageName, String terms, String note,
                                 Instant sentAt) {

    public static TermsRoundResponse from(TermsRound r) {
        return new TermsRoundResponse(r.getId(), r.getRoundNo(), r.getCreatedBy(), r.getTitle(), r.getAmount(),
                r.getStage() == null ? null : r.getStage().getId(),
                r.getStage() == null ? null : r.getStage().getStageCode(),
                r.getStage() == null ? null : r.getStage().getFloor(),
                r.getStage() == null ? null : r.getStage().getName(),
                r.getTerms(), r.getNote(), r.getCreatedAt());
    }
}
