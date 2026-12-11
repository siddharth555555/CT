package com.ct.stage;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.Changes;
import com.ct.attachment.AttachmentRepository;
import com.ct.common.ApiException;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.milestone.MilestoneRepository;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.project.ProjectStatus;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.stage.dto.StagePlanRequest;
import com.ct.stage.dto.StageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A project's stage plan (roadmap F13): built from {@link StageTemplate} rows when the project is
 * created, kept in step with its type and floors, and moved forward by the people doing the work.
 */
@Service
public class StageService {

    private final ProjectStageRepository stages;
    private final StageTemplateRepository templates;
    private final MilestoneRepository milestones;
    private final ProjectRepository projects;
    private final ProjectAccess access;
    private final AttachmentRepository attachments;
    private final AuditLog audit;

    public StageService(ProjectStageRepository stages, StageTemplateRepository templates,
                        MilestoneRepository milestones, ProjectRepository projects, ProjectAccess access,
                        AttachmentRepository attachments, AuditLog audit) {
        this.audit = audit;
        this.stages = stages;
        this.templates = templates;
        this.milestones = milestones;
        this.projects = projects;
        this.access = access;
        this.attachments = attachments;
    }

    /**
     * Makes the project's stages match its type's template and floor count: adds missing stages,
     * removes extra ones and renumbers the rest. Used on create and on every details change.
     *
     * @throws ApiException PLAN_CHANGE_BLOCKED if a stage to remove has started or has milestones
     */
    @Transactional
    public void syncPlan(Project project) {
        List<Slot> wanted = wantedSlots(project);
        Map<String, ProjectStage> existing = new HashMap<>();
        for (ProjectStage stage : stages.findByProjectIdOrderBySeqAsc(project.getId())) {
            existing.put(key(stage.getStageCode(), stage.getFloor()), stage);
        }

        for (Slot slot : wanted) {
            existing.remove(key(slot.template().getStageCode(), slot.floor()));
        }
        for (ProjectStage extra : existing.values()) {
            if (extra.getStatus() != StageStatus.NOT_STARTED || milestones.existsByStageId(extra.getId())) {
                throw new ApiException(ErrorCode.PLAN_CHANGE_BLOCKED);
            }
        }
        stages.deleteAll(existing.values());
        stages.flush();

        Map<String, ProjectStage> kept = new HashMap<>();
        for (ProjectStage stage : stages.findByProjectIdOrderBySeqAsc(project.getId())) {
            kept.put(key(stage.getStageCode(), stage.getFloor()), stage);
        }
        int seq = 1;
        for (Slot slot : wanted) {
            ProjectStage stage = kept.get(key(slot.template().getStageCode(), slot.floor()));
            if (stage == null) {
                stages.save(new ProjectStage(project, slot.template(), slot.floor(), seq));
            } else {
                stage.renumber(seq);
            }
            seq++;
        }
    }

    /** The plan in order. */
    @Transactional(readOnly = true)
    public List<StageResponse> list(Long projectId) {
        List<ProjectStage> plan = stages.findByProjectIdOrderBySeqAsc(projectId);
        var files = attachments.forStages(plan.stream().map(ProjectStage::getId).toList());
        return plan.stream().map(s -> StageResponse.from(s, files.getOrDefault(s.getId(), List.of()))).toList();
    }

    /**
     * Moves a stage. Allowed for the OWNER or the stage's own role. PLANNING stages can move before the
     * project starts; the rest need it ACTIVE. DONE also needs the sign-off and the wait days. The
     * HANDOVER stage marked DONE completes the project.
     */
    @Transactional
    public StageResponse changeStatus(Long projectId, Long stageId, StageStatus status) {
        Project project = projects.getOrThrow(projectId);
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        requireWorkable(project, stage);
        Role role = access.roleOf(projectId);
        if (role != Role.OWNER && role != stage.getRole()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        StageStatus before = stage.getStatus();
        stage.changeStatus(status, Dates.today());
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.STATUS_CHANGED,
                label(stage) + ": " + before + " -> " + status);
        if (status == StageStatus.DONE && HANDOVER.equals(stage.getStageCode())) {
            project.complete();
            audit.record(projectId, AuditTarget.PROJECT, projectId, AuditAction.COMPLETED, "handover done");
        }
        return saved(stage);
    }

    /** Sign-off by the stage's sign-off role (e.g. engineer checks reinforcement before a pour). */
    @Transactional
    public StageResponse signOff(Long projectId, Long stageId) {
        Project project = projects.getOrThrow(projectId);
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        if (stage.getSignoffRole() == null) {
            throw new ApiException(ErrorCode.INVALID_STAGE_STATE);
        }
        requireWorkable(project, stage);
        if (access.roleOf(projectId) != stage.getSignoffRole()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        stage.signOff(CurrentUser.id());
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.SIGNED_OFF, label(stage));
        return saved(stage);
    }

    /** Sets planned dates (null clears). End can't be before start. */
    @Transactional
    public StageResponse plan(Long projectId, Long stageId, StagePlanRequest request) {
        if (request.plannedStart() != null && request.plannedEnd() != null
                && request.plannedEnd().isBefore(request.plannedStart())) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        LocalDate start = stage.getPlannedStart();
        LocalDate end = stage.getPlannedEnd();
        stage.plan(request.plannedStart(), request.plannedEnd());
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.PLANNED, label(stage) + ": " + new Changes()
                .field("start", start, request.plannedStart()).field("end", end, request.plannedEnd()).text());
        return saved(stage);
    }

    /** "SLAB floor 1" or "EXCAVATION", for audit details. */
    /** The last stage of every plan; once DONE, the site is handed over. */
    private static final String HANDOVER = "HANDOVER";

    private static String label(ProjectStage stage) {
        return stage.getStageCode() + (stage.getFloor() == null ? "" : " floor " + stage.getFloor());
    }

    /** PLANNING stages work while the project is PLANNING or ACTIVE; others only while ACTIVE. */
    private static void requireWorkable(Project project, ProjectStage stage) {
        ProjectStatus status = project.getStatus();
        boolean open = status == ProjectStatus.ACTIVE
                || (status == ProjectStatus.PLANNING && stage.getPhase() == StagePhase.PLANNING);
        if (!open) {
            throw new ApiException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
    }

    /**
     * The stages a project should have, in order. A run of consecutive templates with the same
     * floor cycle repeats per floor, floor by floor (COLUMNS 0, SLAB 0, COLUMNS 1, SLAB 1...).
     */
    private List<Slot> wantedSlots(Project project) {
        int floors = project.getFloors() == null ? 1 : project.getFloors();
        List<StageTemplate> all = templates.findByProjectTypeOrderBySeqAsc(project.getProjectType());
        List<Slot> slots = new ArrayList<>();
        int i = 0;
        while (i < all.size()) {
            StageTemplate t = all.get(i);
            if (t.getFloorCycle() == null) {
                slots.add(new Slot(t, null));
                i++;
                continue;
            }
            int end = i;
            while (end < all.size() && Objects.equals(all.get(end).getFloorCycle(), t.getFloorCycle())) {
                end++;
            }
            for (int floor = 0; floor < floors; floor++) {
                for (StageTemplate inRun : all.subList(i, end)) {
                    slots.add(new Slot(inRun, floor));
                }
            }
            i = end;
        }
        return slots;
    }

    private StageResponse saved(ProjectStage stage) {
        stages.flush();
        return StageResponse.from(stage,
                attachments.forStages(List.of(stage.getId())).getOrDefault(stage.getId(), List.of()));
    }

    private static String key(String code, Integer floor) {
        return code + "#" + floor;
    }

    private record Slot(StageTemplate template, Integer floor) {
    }
}
