package com.ct.milestone;

import com.ct.common.Text;
import com.ct.milestone.dto.CreateMilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import com.ct.payment.PaymentService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.stage.ProjectStage;
import com.ct.stage.ProjectStageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Contract payment milestones (roadmap F12). Can be set up before the project starts;
 * requesting payment needs an ACTIVE project.
 */
@Service
public class MilestoneService {

    private final MilestoneRepository milestones;
    private final ProjectRepository projects;
    private final ProjectStageRepository stages;
    private final PaymentService paymentService;

    public MilestoneService(MilestoneRepository milestones, ProjectRepository projects,
                            ProjectStageRepository stages, PaymentService paymentService) {
        this.milestones = milestones;
        this.projects = projects;
        this.stages = stages;
        this.paymentService = paymentService;
    }

    @Transactional
    public MilestoneResponse create(Long projectId, CreateMilestoneRequest request) {
        Project project = projects.getOrThrow(projectId);
        ProjectStage stage = request.stageId() == null ? null : stages.getOrThrow(request.stageId(), projectId);
        Milestone milestone = milestones.save(new Milestone(project, stage, request.title().trim(), request.amount()));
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

    /** Contractor asks for payment of a milestone. Project must be ACTIVE. */
    @Transactional
    public MilestoneResponse request(Long projectId, Long milestoneId, Long userId) {
        projects.getOrThrow(projectId).requireActive();
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.request(userId);
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse approve(Long projectId, Long milestoneId, Long userId) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.approve(userId);
        return saved(milestone);
    }

    @Transactional
    public MilestoneResponse reject(Long projectId, Long milestoneId, Long userId, String note) {
        Milestone milestone = milestones.getOrThrow(milestoneId, projectId);
        milestone.reject(userId, Text.trimToNull(note));
        return saved(milestone);
    }

    /** Writes now so ids and timestamps are current in the response. */
    private MilestoneResponse saved(Milestone milestone) {
        milestones.flush();
        return MilestoneResponse.from(milestone, paymentService.forMilestone(milestone));
    }
}
