package com.ct.milestone;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.attachment.AttachmentRepository;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.milestone.dto.MilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import com.ct.payment.PaymentService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.security.CurrentUser;
import com.ct.stage.ProjectStage;
import com.ct.stage.ProjectStageRepository;
import com.ct.stage.StageStatus;
import com.ct.terms.TermsRound;
import com.ct.terms.TermsRoundRepository;
import com.ct.terms.TermsSides;
import com.ct.terms.dto.TermsRoundResponse;
import com.ct.user.AppUser;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Payment milestones (roadmap F12, F34): terms agreed between the owner and one service provider.
 *
 * <ul>
 *   <li>The owner or the payee proposes; the other side accepts, declines or sends back changes (the
 *       next round). The sender may withdraw. Every round is kept. Accepted terms are locked.</li>
 *   <li>Only the payee requests payment, and only after a linked stage is DONE.</li>
 *   <li>The owner approves or rejects the request (APPROVE_MILESTONE, checked in the controller).</li>
 * </ul>
 * Who may answer or withdraw is checked by {@link TermsSides}.
 */
@Service
public class MilestoneService {

    private final MilestoneRepository milestones;
    private final TermsRoundRepository rounds;
    private final ProjectRepository projects;
    private final ProjectStageRepository stages;
    private final TermsSides sides;
    private final PaymentService paymentService;
    private final AttachmentRepository attachments;
    private final AuditLog audit;

    public MilestoneService(MilestoneRepository milestones, TermsRoundRepository rounds, ProjectRepository projects,
                            ProjectStageRepository stages, TermsSides sides, PaymentService paymentService,
                            AttachmentRepository attachments, AuditLog audit) {
        this.audit = audit;
        this.milestones = milestones;
        this.rounds = rounds;
        this.projects = projects;
        this.stages = stages;
        this.sides = sides;
        this.paymentService = paymentService;
        this.attachments = attachments;
    }

    /** Owner or the payee proposes new terms (round 1). */
    @Transactional
    public MilestoneResponse propose(Long projectId, MilestoneRequest request) {
        Project project = projects.getOrThrow(projectId);
        AppUser payee = sides.party(projectId, request.payeeUserId());
        sides.requireOwnerOrParty(projectId, payee);
        Milestone milestone = milestones.save(new Milestone(project, stage(projectId, request.stageId()), payee,
                request.title().trim(), request.amount(), Text.trimToNull(request.terms()), CurrentUser.id()));
        rounds.save(TermsRound.of(milestone, Text.trimToNull(request.note())));
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.PROPOSED, terms(milestone));
        return saved(milestone);
    }

    /**
     * The answering side sends back changed terms: the next round, and the turn passes. Only while
     * waiting for an answer (INVALID_MILESTONE_STATE otherwise); the payee can't change (INVALID_PAYEE).
     */
    @Transactional
    public MilestoneResponse counter(Long projectId, Long milestoneId, MilestoneRequest request) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        sides.requireAnsweringSide(projectId, milestone);
        if (!milestone.getPayee().getId().equals(request.payeeUserId())) {
            throw new ApiException(ErrorCode.INVALID_PAYEE);
        }
        milestone.counter(stage(projectId, request.stageId()), request.title().trim(), request.amount(),
                Text.trimToNull(request.terms()), CurrentUser.id());
        rounds.save(TermsRound.of(milestone, Text.trimToNull(request.note())));
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.COUNTERED, terms(milestone));
        return saved(milestone);
    }

    /** The answering side accepts the current round: terms are final. */
    @Transactional
    public MilestoneResponse accept(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        sides.requireAnsweringSide(projectId, milestone);
        milestone.accept(CurrentUser.id());
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.ACCEPTED);
        return saved(milestone);
    }

    /** The answering side turns it down. */
    @Transactional
    public MilestoneResponse decline(Long projectId, Long milestoneId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        sides.requireAnsweringSide(projectId, milestone);
        milestone.decline(CurrentUser.id(), Text.trimToNull(note));
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.DECLINED, note);
        return saved(milestone);
    }

    /** The side that sent the current round takes it back before it's answered. */
    @Transactional
    public MilestoneResponse withdraw(Long projectId, Long milestoneId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        sides.requireSendingSide(projectId, milestone);
        milestone.withdraw(CurrentUser.id(), Text.trimToNull(note));
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.WITHDRAWN, note);
        return saved(milestone);
    }

    /**
     * Filtered page, each with what's been paid against it. Search matches title and terms; the date
     * range is on when it was first proposed; {@code waiting} keeps those waiting for the caller's answer.
     */
    @Transactional(readOnly = true)
    public PageResponse<MilestoneResponse> list(Long projectId, ListParams params, List<MilestoneStatus> statuses,
                                                Long payeeUserId, boolean waiting) {
        String text = params.text();
        Specification<Milestone> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("project").get("id"), projectId));
            if (text != null) {
                where.add(cb.or(Specs.contains(cb, root.get("title"), text), Specs.contains(cb, root.get("terms"), text)));
            }
            if (statuses != null && !statuses.isEmpty()) {
                where.add(root.get("status").in(statuses));
            }
            if (payeeUserId != null) {
                where.add(cb.equal(root.get("payee").get("id"), payeeUserId));
            }
            if (waiting) {
                where.add(sides.waitingForCaller(projectId, cb, root, "payee",
                        cb.equal(root.get("status"), MilestoneStatus.PROPOSED)));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<Milestone> page = milestones.findAll(spec, params.pageable("createdAt", "id"));
        Map<Long, BigDecimal> paid = paymentService.paidByMilestone(projectId);
        var files = attachments.forMilestones(page.getContent().stream().map(Milestone::getId).toList());
        return PageResponse.of(page, m -> MilestoneResponse.from(m,
                paymentService.forMilestone(m, paid.getOrDefault(m.getId(), BigDecimal.ZERO)),
                files.getOrDefault(m.getId(), List.of())));
    }

    /** One milestone with what's been paid against it. */
    @Transactional(readOnly = true)
    public MilestoneResponse get(Long projectId, Long milestoneId) {
        return response(milestones.getOrThrow(milestoneId, projectId));
    }

    /** Every round of one milestone, first to last. */
    @Transactional(readOnly = true)
    public List<TermsRoundResponse> rounds(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        return rounds.findByMilestoneIdOrderByRoundNoAsc(milestone.getId()).stream()
                .map(TermsRoundResponse::from).toList();
    }

    /** Only the payee asks for payment. */
    @Transactional
    public MilestoneResponse request(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        if (!milestone.getPayee().getId().equals(CurrentUser.id())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        milestone.request(CurrentUser.id());
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.REQUESTED);
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse approve(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.approve(CurrentUser.id());
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.APPROVED);
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse reject(Long projectId, Long milestoneId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.reject(CurrentUser.id(), Text.trimToNull(note));
        audit.record(projectId, AuditTarget.MILESTONE, milestone.getId(), AuditAction.REJECTED, note);
        return saved(milestone);
    }

    private ProjectStage stage(Long projectId, Long stageId) {
        if (stageId == null) {
            return null;
        }
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        if (stage.getStatus() == StageStatus.SKIPPED) {
            throw new ApiException(ErrorCode.INVALID_STAGE_STATE);
        }
        return stage;
    }

    /** Writes now so ids and timestamps are current in the response. */
    private MilestoneResponse saved(Milestone milestone) {
        milestones.flush();
        return response(milestone);
    }

    private MilestoneResponse response(Milestone milestone) {
        return MilestoneResponse.from(milestone, paymentService.forMilestone(milestone),
                attachments.forMilestones(List.of(milestone.getId())).getOrDefault(milestone.getId(), List.of()));
    }

    /** "Title, amount 50000, round 2", for the audit detail. */
    private static String terms(Milestone t) {
        return t.getTitle() + (t.getAmount() == null ? "" : ", amount " + t.getAmount().stripTrailingZeros().toPlainString())
                + ", round " + t.getRoundNo();
    }
}
