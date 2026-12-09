package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.Text;
import com.ct.milestone.dto.MilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import com.ct.payment.PaymentService;
import com.ct.project.Project;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.project.ProjectRepository;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.stage.ProjectStage;
import com.ct.stage.ProjectStageRepository;
import com.ct.user.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Payment milestones (roadmap F12, F34): terms agreed between the owner and one service provider.
 *
 * <ul>
 *   <li>The owner or the payee proposes or revises; the other side accepts or declines.</li>
 *   <li>Only the payee requests payment, and only after a linked stage is DONE.</li>
 *   <li>The owner approves or rejects the request (APPROVE_MILESTONE, checked in the controller).</li>
 * </ul>
 */
@Service
public class MilestoneService {

    private final MilestoneRepository milestones;
    private final ProjectRepository projects;
    private final ProjectStageRepository stages;
    private final ProjectMemberRepository members;
    private final ProjectAccess access;
    private final PaymentService paymentService;

    public MilestoneService(MilestoneRepository milestones, ProjectRepository projects,
                            ProjectStageRepository stages, ProjectMemberRepository members, ProjectAccess access,
                            PaymentService paymentService) {
        this.milestones = milestones;
        this.projects = projects;
        this.stages = stages;
        this.members = members;
        this.access = access;
        this.paymentService = paymentService;
    }

    /** Owner or the payee proposes new terms. */
    @Transactional
    public MilestoneResponse propose(Long projectId, MilestoneRequest request) {
        Project project = projects.getOrThrow(projectId);
        AppUser payee = payee(projectId, request.payeeUserId());
        requireOwnerOrPayee(projectId, payee);
        ProjectStage stage = stage(projectId, request.stageId());
        Milestone milestone = milestones.save(new Milestone(project, stage, payee, request.title().trim(),
                request.amount(), CurrentUser.id()));
        return saved(milestone);
    }

    /** Owner or the payee changes the terms; they go back to PROPOSED. Not once anything was paid. */
    @Transactional
    public MilestoneResponse revise(Long projectId, Long milestoneId, MilestoneRequest request) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        requireOwnerOrPayee(projectId, milestone.getPayee());
        if (paymentService.hasMilestonePayments(milestoneId)) {
            throw new ApiException(ErrorCode.INVALID_MILESTONE_STATE);
        }
        AppUser payee = payee(projectId, request.payeeUserId());
        requireOwnerOrPayee(projectId, payee);
        milestone.revise(stage(projectId, request.stageId()), payee, request.title().trim(), request.amount(),
                CurrentUser.id());
        return saved(milestone);
    }

    /** The side that didn't propose agrees. */
    @Transactional
    public MilestoneResponse accept(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        requireOtherSide(projectId, milestone);
        milestone.accept(CurrentUser.id());
        return saved(milestone);
    }

    /** The side that didn't propose turns it down. */
    @Transactional
    public MilestoneResponse decline(Long projectId, Long milestoneId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        requireOtherSide(projectId, milestone);
        milestone.decline(CurrentUser.id(), Text.trimToNull(note));
        return saved(milestone);
    }

    /** Oldest first, each with what's been paid against it. */
    @Transactional(readOnly = true)
    public List<MilestoneResponse> list(Long projectId) {
        Map<Long, BigDecimal> paid = paymentService.paidByMilestone(projectId);
        return milestones.findByProjectIdOrderByIdAsc(projectId).stream()
                .map(m -> MilestoneResponse.from(m,
                        paymentService.forMilestone(m, paid.getOrDefault(m.getId(), BigDecimal.ZERO))))
                .toList();
    }

    /** Only the payee asks for payment. */
    @Transactional
    public MilestoneResponse request(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        if (!isCaller(milestone.getPayee())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        milestone.request(CurrentUser.id());
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse approve(Long projectId, Long milestoneId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.approve(CurrentUser.id());
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse reject(Long projectId, Long milestoneId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.reject(CurrentUser.id(), Text.trimToNull(note));
        return saved(milestone);
    }

    /** An active member who isn't an owner, else INVALID_PAYEE. */
    private AppUser payee(Long projectId, Long userId) {
        return members.findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, userId)
                .filter(m -> m.getRole() != Role.OWNER)
                .map(ProjectMember::getUser)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_PAYEE));
    }

    private ProjectStage stage(Long projectId, Long stageId) {
        return stageId == null ? null : stages.getOrThrow(stageId, projectId);
    }

    private void requireOwnerOrPayee(Long projectId, AppUser payee) {
        if (access.roleOf(projectId) != Role.OWNER && !isCaller(payee)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    /** Payee proposed -> an owner answers; owner side proposed -> the payee answers. */
    private void requireOtherSide(Long projectId, Milestone milestone) {
        boolean allowed = milestone.isProposedByPayee()
                ? access.roleOf(projectId) == Role.OWNER
                : isCaller(milestone.getPayee());
        if (!allowed) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private static boolean isCaller(AppUser user) {
        return user != null && user.getId().equals(CurrentUser.id());
    }

    /** Writes now so ids and timestamps are current in the response. */
    private MilestoneResponse saved(Milestone milestone) {
        milestones.flush();
        return MilestoneResponse.from(milestone, paymentService.forMilestone(milestone));
    }
}
