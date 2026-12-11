package com.ct.milestone.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneStatus;
import com.ct.payment.PaymentSummary;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A milestone as it stands now: its current round's terms, who acts next, and money against it.
 *
 * @param attachments the payee's proof of work for the payment request, oldest first
 */
public record MilestoneResponse(Long id, String title, BigDecimal amount, Long payeeUserId, String payeeName,
                                Long stageId, String stageCode, Integer stageFloor, String stageName, String terms, int roundNo,
                                MilestoneStatus status, Long proposedBy, Long agreedBy, Instant agreedAt,
                                Long requestedBy, Instant requestedAt, Long decidedBy, Instant decidedAt,
                                String decisionNote, Instant createdAt, PaymentSummary money,
                                List<AttachmentResponse> attachments) {

    public static MilestoneResponse from(Milestone m, PaymentSummary money, List<AttachmentResponse> attachments) {
        return new MilestoneResponse(m.getId(), m.getTitle(), m.getAmount(),
                m.getPayee() == null ? null : m.getPayee().getId(),
                m.getPayee() == null ? null : m.getPayee().getName(),
                m.getStage() == null ? null : m.getStage().getId(),
                m.getStage() == null ? null : m.getStage().getStageCode(),
                m.getStage() == null ? null : m.getStage().getFloor(),
                m.getStage() == null ? null : m.getStage().getName(),
                m.getTerms(), m.getRoundNo(), m.getStatus(), m.getProposedBy(), m.getAgreedBy(), m.getAgreedAt(),
                m.getRequestedBy(), m.getRequestedAt(), m.getDecidedBy(), m.getDecidedAt(), m.getDecisionNote(),
                m.getCreatedAt(), money, attachments);
    }
}
