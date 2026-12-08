package com.ct.milestone.dto;

import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneStatus;
import com.ct.payment.PaymentSummary;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * @param stageCode null if the milestone isn't tied to a stage
 * @param money     amount / paid / balance / payment status
 */
public record MilestoneResponse(Long id, String title, BigDecimal amount, Long stageId, String stageCode,
                                MilestoneStatus status, Long requestedBy, Instant requestedAt, Long decidedBy,
                                Instant decidedAt, String decisionNote, PaymentSummary money) {

    public static MilestoneResponse from(Milestone m, PaymentSummary money) {
        return new MilestoneResponse(m.getId(), m.getTitle(), m.getAmount(),
                m.getStage() == null ? null : m.getStage().getId(),
                m.getStage() == null ? null : m.getStage().getStageCode(),
                m.getStatus(), m.getRequestedBy(), m.getRequestedAt(), m.getDecidedBy(), m.getDecidedAt(),
                m.getDecisionNote(), money);
    }
}
