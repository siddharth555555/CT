package com.ct.terms;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.user.AppUser;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Component;

/**
 * The "who" rules shared by every negotiation (milestones, agreements). There are two sides: any
 * owner of the project, and the party (one non-owner member).
 *
 * <ul>
 *   <li>Only an owner or the party proposes.</li>
 *   <li>The side that did NOT send the current round answers it: accept, decline or send changes.</li>
 *   <li>The side that sent it may withdraw it.</li>
 * </ul>
 * Each check fails with ACCESS_DENIED.
 */
@Component
public class TermsSides {

    private final ProjectMemberRepository members;
    private final ProjectAccess access;

    public TermsSides(ProjectMemberRepository members, ProjectAccess access) {
        this.members = members;
        this.access = access;
    }

    /** An active member who isn't an owner, else INVALID_PAYEE. */
    public AppUser party(Long projectId, Long userId) {
        return members.findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, userId)
                .filter(m -> m.getRole() != Role.OWNER)
                .map(ProjectMember::getUser)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_PAYEE));
    }

    /** The caller is an owner or this party. */
    public void requireOwnerOrParty(Long projectId, AppUser party) {
        if (!isOwner(projectId) && !isCaller(party)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    /** The caller is on the side that answers the current round. */
    public void requireAnsweringSide(Long projectId, Negotiable terms) {
        if (!isAnsweringSide(projectId, terms)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    /** The caller is on the side that sent the current round. */
    public void requireSendingSide(Long projectId, Negotiable terms) {
        boolean sender = terms.isProposedByParty() ? isCaller(terms.party()) : isOwner(projectId);
        if (!sender) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    /**
     * List filter "waiting for me": rows still waiting for an answer where the caller is on the
     * answering side. An owner answers rounds the party sent; the party answers rounds the owner side sent.
     */
    public Predicate waitingForCaller(Long projectId, CriteriaBuilder cb, Root<?> root, String partyAttribute,
                                      Predicate awaitingAnswer) {
        Path<Long> partyId = root.get(partyAttribute).get("id");
        Path<Long> proposedBy = root.get("proposedBy");
        Predicate turn = isOwner(projectId)
                ? cb.equal(proposedBy, partyId)
                : cb.and(cb.equal(partyId, CurrentUser.id()), cb.or(cb.isNull(proposedBy), cb.notEqual(proposedBy, partyId)));
        return cb.and(awaitingAnswer, turn);
    }

    private boolean isAnsweringSide(Long projectId, Negotiable terms) {
        return terms.isProposedByParty() ? isOwner(projectId) : isCaller(terms.party());
    }

    private boolean isOwner(Long projectId) {
        return access.roleOf(projectId) == Role.OWNER;
    }

    private static boolean isCaller(AppUser user) {
        return user != null && user.getId().equals(CurrentUser.id());
    }
}
