package com.ct.agreement;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.agreement.dto.AgreementRequest;
import com.ct.agreement.dto.AgreementResponse;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.security.CurrentUser;
import com.ct.terms.TermsRound;
import com.ct.terms.TermsRoundRepository;
import com.ct.terms.TermsSides;
import com.ct.terms.dto.TermsRoundResponse;
import com.ct.user.AppUser;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Agreements between the owner side and one service provider, negotiated in rounds: one side
 * proposes, the other accepts, declines or sends back changes; the sender may withdraw. Every round
 * is kept; accepted terms are locked. Who may act is checked by {@link TermsSides}.
 */
@Service
public class AgreementService {

    private final AgreementRepository agreements;
    private final TermsRoundRepository rounds;
    private final ProjectRepository projects;
    private final TermsSides sides;
    private final AuditLog audit;

    public AgreementService(AgreementRepository agreements, TermsRoundRepository rounds, ProjectRepository projects,
                            TermsSides sides, AuditLog audit) {
        this.audit = audit;
        this.agreements = agreements;
        this.rounds = rounds;
        this.projects = projects;
        this.sides = sides;
    }

    /** Owner or the party proposes (round 1). The party must be a non-owner member (INVALID_PAYEE). */
    @Transactional
    public AgreementResponse propose(Long projectId, AgreementRequest request) {
        Project project = projects.getOrThrow(projectId);
        if (request.partyUserId() == null) {
            throw new ApiException(ErrorCode.INVALID_PAYEE);
        }
        AppUser party = sides.party(projectId, request.partyUserId());
        sides.requireOwnerOrParty(projectId, party);
        Agreement agreement = agreements.save(new Agreement(project, party, request.title().trim(),
                request.terms().trim(), request.amount(), CurrentUser.id()));
        rounds.save(TermsRound.of(agreement, Text.trimToNull(request.note())));
        audit.record(projectId, AuditTarget.AGREEMENT, agreement.getId(), AuditAction.PROPOSED, terms(agreement));
        return saved(agreement);
    }

    /** The answering side sends back changed terms (next round). Only while waiting for an answer. */
    @Transactional
    public AgreementResponse counter(Long projectId, Long agreementId, AgreementRequest request) {
        Agreement agreement = agreements.getOrThrow(agreementId, projectId);
        sides.requireAnsweringSide(projectId, agreement);
        agreement.counter(request.title().trim(), request.terms().trim(), request.amount(), CurrentUser.id());
        rounds.save(TermsRound.of(agreement, Text.trimToNull(request.note())));
        audit.record(projectId, AuditTarget.AGREEMENT, agreement.getId(), AuditAction.COUNTERED, terms(agreement));
        return saved(agreement);
    }

    /** The answering side accepts the current round: the agreement is final. */
    @Transactional
    public AgreementResponse accept(Long projectId, Long agreementId) {
        Agreement agreement = agreements.getOrThrow(agreementId, projectId);
        sides.requireAnsweringSide(projectId, agreement);
        agreement.accept(CurrentUser.id());
        audit.record(projectId, AuditTarget.AGREEMENT, agreement.getId(), AuditAction.ACCEPTED);
        return saved(agreement);
    }

    @Transactional
    public AgreementResponse decline(Long projectId, Long agreementId, String note) {
        Agreement agreement = agreements.getOrThrow(agreementId, projectId);
        sides.requireAnsweringSide(projectId, agreement);
        agreement.decline(CurrentUser.id(), Text.trimToNull(note));
        audit.record(projectId, AuditTarget.AGREEMENT, agreement.getId(), AuditAction.DECLINED, note);
        return saved(agreement);
    }

    /** The side that sent the current round takes it back before it's answered. */
    @Transactional
    public AgreementResponse withdraw(Long projectId, Long agreementId, String note) {
        Agreement agreement = agreements.getOrThrow(agreementId, projectId);
        sides.requireSendingSide(projectId, agreement);
        agreement.withdraw(CurrentUser.id(), Text.trimToNull(note));
        audit.record(projectId, AuditTarget.AGREEMENT, agreement.getId(), AuditAction.WITHDRAWN, note);
        return saved(agreement);
    }

    @Transactional(readOnly = true)
    public AgreementResponse get(Long projectId, Long agreementId) {
        return AgreementResponse.from(agreements.getOrThrow(agreementId, projectId));
    }

    /**
     * Filtered page. Search matches title and terms; the date range is on when it was first proposed;
     * {@code waiting} keeps those waiting for the caller's answer.
     */
    @Transactional(readOnly = true)
    public PageResponse<AgreementResponse> list(Long projectId, ListParams params, List<AgreementStatus> statuses,
                                                Long partyUserId, boolean waiting) {
        String text = params.text();
        Specification<Agreement> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("project").get("id"), projectId));
            if (text != null) {
                where.add(cb.or(Specs.contains(cb, root.get("title"), text), Specs.contains(cb, root.get("terms"), text)));
            }
            if (statuses != null && !statuses.isEmpty()) {
                where.add(root.get("status").in(statuses));
            }
            if (partyUserId != null) {
                where.add(cb.equal(root.get("partyUser").get("id"), partyUserId));
            }
            if (waiting) {
                where.add(sides.waitingForCaller(projectId, cb, root, "partyUser",
                        cb.equal(root.get("status"), AgreementStatus.PROPOSED)));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        return PageResponse.of(agreements.findAll(spec, params.pageable("createdAt", "id")), AgreementResponse::from);
    }

    /** Every round of one agreement, first to last. */
    @Transactional(readOnly = true)
    public List<TermsRoundResponse> rounds(Long projectId, Long agreementId) {
        Agreement agreement = agreements.getOrThrow(agreementId, projectId);
        return rounds.findByAgreementIdOrderByRoundNoAsc(agreement.getId()).stream()
                .map(TermsRoundResponse::from).toList();
    }

    /** Writes now so ids and timestamps are current in the response. */
    private AgreementResponse saved(Agreement agreement) {
        agreements.flush();
        return AgreementResponse.from(agreement);
    }

    /** "Title, amount 50000, round 2", for the audit detail. */
    private static String terms(Agreement t) {
        return t.getTitle() + (t.getAmount() == null ? "" : ", amount " + t.getAmount().stripTrailingZeros().toPlainString())
                + ", round " + t.getRoundNo();
    }
}
