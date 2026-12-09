package com.ct.milestone.dto;

import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneStatus;
import com.ct.payment.PaymentSummary;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * @param stageCode  null if the milestone isn't tied to a stage
 * @param stageFloor floor of the linked stage, if per-floor
 * @param money      amount / paid / balance / payment status
 */
public record MilestoneResponse(Long id, String title, BigDecimal amount, Long payeeUserId, String payeeName,
                                Long stageId, String stageCode, Integer stageFloor, MilestoneStatus status,
                                Long proposedBy, Long agreedBy, Instant agreedAt, Long requestedBy,
                                Instant requestedAt, Long decidedBy, Instant decidedAt, String decisionNote,
                                PaymentSummary money) {

    public static MilestoneResponse from(Milestone m, PaymentSummary money) {
        return new MilestoneResponse(m.getId(), m.getTitle(), m.getAmount(),
                m.getPayee() == null ? null : m.getPayee().getId(),
                m.getPayee() == null ? null : m.getPayee().getName(),
                m.getStage() == null ? null : m.getStage().getId(),
                m.getStage() == null ? null : m.getStage().getStageCode(),
                m.getStage() == null ? null : m.getStage().getFloor(),
                m.getStatus(), m.getProposedBy(), m.getAgreedBy(), m.getAgreedAt(), m.getRequestedBy(),
                m.getRequestedAt(), m.getDecidedBy(), m.getDecidedAt(), m.getDecisionNote(), money);
    }
}
