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
import com.ct.milestone.MilestoneStatus;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.project.ProjectStatus;
import com.ct.project.ProjectType;
import com.ct.rbac.Permission;
import com.ct.common.Text;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.stage.dto.StagePlanRequest;
import com.ct.stage.dto.StageRequest;
import com.ct.stage.dto.StageTemplateSummary;
import com.ct.stage.dto.StageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A project's stage plan (roadmap F13): built from {@link StageTemplate} rows when the project is
 * created, kept in step with its type and floors, and moved forward by the people doing the work.
 *
 * <p>The owner or site lead (EDIT_PROJECT) fits the plan to the job: add, rename and re-gate, reorder, and
 * skip or restore stages. Nothing is deleted by hand; skipped stages keep their history.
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
     * Builds a new site's stage plan from the chosen source and returns how to name it ("Standard", the
     * template's name, "Copy of <site>", "Empty"). Per-floor stages repeat for the site's floors; stages the
     * source had removed come in as SKIPPED.
     *
     * @throws ApiException PLAN_SOURCE_REQUIRED without the template's name or the site to copy;
     *                      TEMPLATE_NOT_FOUND; PROJECT_NOT_FOUND if the caller isn't on the site to copy
     */
    @Transactional
    public String buildPlan(Project project, PlanSource source, String templateName, Long fromProjectId) {
        PlanSource from = source == null ? PlanSource.STANDARD : source;
        List<StageTemplate> rows;
        String planName;
        switch (from) {
            case TEMPLATE -> {
                String name = Text.trimToNull(templateName);
                if (name == null) {
                    throw new ApiException(ErrorCode.PLAN_SOURCE_REQUIRED);
                }
                rows = templates.getOrThrow(CurrentUser.id(), name);
                planName = name;
            }
            case SITE -> {
                if (fromProjectId == null) {
                    throw new ApiException(ErrorCode.PLAN_SOURCE_REQUIRED);
                }
                if (!access.has(fromProjectId, Permission.VIEW_PROJECT)) {
                    throw new ApiException(ErrorCode.PROJECT_NOT_FOUND);
                }
                Project other = projects.getOrThrow(fromProjectId);
                rows = patternOf(stages.findByProjectIdOrderBySeqAsc(fromProjectId), other.getProjectType(), null, null);
                planName = "Copy of " + other.getName();
            }
            case EMPTY -> {
                rows = standard(project.getProjectType()).stream()
                        .filter(t -> HANDOVER.equals(t.getStageCode())).toList();
                planName = "Empty";
            }
            default -> {
                rows = standard(project.getProjectType());
                planName = "Standard";
            }
        }
        int seq = 1;
        for (Slot slot : wantedSlots(rows, floorsOf(project))) {
            stages.save(new ProjectStage(project, slot.template(), slot.floor(), seq++));
        }
        return planName;
    }

    /**
     * Keeps the plan in step with the site's details. Floors changed: per-floor stages (standard or the
     * site's own) are added or dropped by repeating the site's own ground-floor stages, with their names,
     * roles, gates and skips. Type changed: the new type's standard stages are added and the old type's
     * dropped; stages people added stay.
     *
     * <p>Everything else survives: skipped stages stay skipped (and aren't re-added), and the current order
     * is kept. A new stage goes right after the stage before it in the pattern (e.g. COLUMNS floor 2 after
     * SLAB floor 1).
     *
     * @throws ApiException PLAN_CHANGE_BLOCKED if a stage to remove has started or has milestones
     */
    @Transactional
    public void syncPlan(Project project, boolean typeChanged) {
        List<ProjectStage> plan = new ArrayList<>(stages.findByProjectIdOrderBySeqAsc(project.getId()));
        List<StageTemplate> pattern = typeChanged || plan.isEmpty()
                ? standard(project.getProjectType())
                : patternOf(plan, project.getProjectType(), null, null);
        Set<String> patternCodes = new HashSet<>();
        for (StageTemplate t : pattern) {
            patternCodes.add(t.getStageCode());
        }
        List<Slot> wanted = wantedSlots(pattern, floorsOf(project));
        Set<String> wantedKeys = new HashSet<>();
        for (Slot slot : wanted) {
            wantedKeys.add(key(slot.template().getStageCode(), slot.floor()));
        }
        // On a type change only standard stages go; otherwise only the floors' copies of pattern stages.
        List<ProjectStage> extras = plan.stream()
                .filter(s -> !wantedKeys.contains(key(s.getStageCode(), s.getFloor())))
                .filter(s -> typeChanged ? !s.isCustom() : patternCodes.contains(s.getStageCode()))
                .toList();
        for (ProjectStage extra : extras) {
            boolean untouched = extra.getStatus() == StageStatus.NOT_STARTED
                    || extra.getStatus() == StageStatus.SKIPPED;
            if (!untouched || milestones.existsByStageId(extra.getId())) {
                throw new ApiException(ErrorCode.PLAN_CHANGE_BLOCKED);
            }
        }
        stages.deleteAll(extras);
        stages.flush();
        plan.removeAll(extras);

        Map<String, ProjectStage> byKey = new HashMap<>();
        for (ProjectStage stage : plan) {
            byKey.put(key(stage.getStageCode(), stage.getFloor()), stage);
        }
        ProjectStage previous = null;
        for (Slot slot : wanted) {
            ProjectStage stage = byKey.get(key(slot.template().getStageCode(), slot.floor()));
            if (stage == null) {
                stage = new ProjectStage(project, slot.template(), slot.floor(), 0);
                plan.add(previous == null ? 0 : plan.indexOf(previous) + 1, stage);
            }
            previous = stage;
        }
        renumber(plan);
        stages.saveAll(plan);
    }

    /** The caller's saved stage templates, by name. */
    @Transactional(readOnly = true)
    public List<StageTemplateSummary> myTemplates() {
        return templates.summariesFor(CurrentUser.id());
    }

    /**
     * Saves this site's plan as the caller's template: once-per-site stages as they are, per-floor stages from
     * the ground floor, removed stages marked skipped. Status, dates and sign-offs are not kept.
     *
     * @throws ApiException TEMPLATE_EXISTS if the caller already has a template with this name
     */
    @Transactional
    public StageTemplateSummary saveAsTemplate(Long projectId, String name) {
        Project project = projects.getOrThrow(projectId);
        String templateName = name.trim();
        Long me = CurrentUser.id();
        if (templates.existsByOwnerUserIdAndTemplateName(me, templateName)) {
            throw new ApiException(ErrorCode.TEMPLATE_EXISTS);
        }
        List<StageTemplate> rows = templates.saveAll(
                patternOf(stages.findByProjectIdOrderBySeqAsc(projectId), project.getProjectType(), me, templateName));
        audit.record(projectId, AuditTarget.PROJECT, projectId, AuditAction.SAVED, "stage plan as template " + templateName);
        return new StageTemplateSummary(templateName, project.getProjectType(), rows.size());
    }

    /**
     * Renames one of the caller's templates. Sites set up from it keep their plan and their old plan name.
     *
     * @throws ApiException TEMPLATE_NOT_FOUND; TEMPLATE_EXISTS if the new name is taken
     */
    @Transactional
    public StageTemplateSummary renameTemplate(String name, String newName) {
        Long me = CurrentUser.id();
        List<StageTemplate> rows = templates.getOrThrow(me, name);
        String target = newName.trim();
        if (!target.equals(name) && templates.existsByOwnerUserIdAndTemplateName(me, target)) {
            throw new ApiException(ErrorCode.TEMPLATE_EXISTS);
        }
        rows.forEach(t -> t.rename(target));
        return new StageTemplateSummary(target, rows.getFirst().getProjectType(), rows.size());
    }

    /** Deletes one of the caller's templates; sites set up from it don't change. @throws ApiException TEMPLATE_NOT_FOUND */
    @Transactional
    public void deleteTemplate(String name) {
        templates.deleteAll(templates.getOrThrow(CurrentUser.id(), name));
    }

    /**
     * Adds a stage of the site's own, e.g. "Borewell" or "Compound wall", after {@code afterStageId} (or
     * first). It takes the phase of the stage before it, so a stage put among the planning stages can
     * move before the site starts.
     *
     * @throws ApiException PROJECT_COMPLETED after handover; STAGE_AFTER_HANDOVER if put after HANDOVER;
     *                      INVALID_STAGE_ROLE for a viewer or supplier role; STAGE_NOT_FOUND
     */
    @Transactional
    public StageResponse add(Long projectId, StageRequest request) {
        Project project = projects.getOrThrow(projectId);
        project.requireNotCompleted();
        requireWorkingRoles(request);
        List<ProjectStage> plan = new ArrayList<>(stages.findByProjectIdOrderBySeqAsc(projectId));
        int at = 0;
        StagePhase phase = plan.isEmpty() ? StagePhase.PLANNING : plan.getFirst().getPhase();
        if (request.afterStageId() != null) {
            ProjectStage after = stages.getOrThrow(request.afterStageId(), projectId);
            if (HANDOVER.equals(after.getStageCode())) {
                throw new ApiException(ErrorCode.STAGE_AFTER_HANDOVER);
            }
            at = plan.indexOf(after) + 1;
            phase = after.getPhase();
        }
        // Max + 1, not count + 1: templates and copied plans bring their own numbers.
        int next = plan.stream().filter(ProjectStage::isCustom)
                .mapToInt(s -> customNumber(s.getStageCode())).max().orElse(0) + 1;
        ProjectStage stage = new ProjectStage(project, ProjectStage.CUSTOM_PREFIX + next,
                request.name().trim(), phase, request.floor(), 0, request.role(), request.signoffRole(),
                request.waitDays());
        plan.add(at, stage);
        renumber(plan);
        stages.saveAll(plan);
        stages.flush();
        audit.record(projectId, AuditTarget.STAGE, stage.getId(), AuditAction.ADDED, label(stage));
        return saved(stage);
    }

    /** The n of CUSTOM_n, or 0 if the code doesn't end in a number. */
    private static int customNumber(String code) {
        try {
            return Integer.parseInt(code.substring(ProjectStage.CUSTOM_PREFIX.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Renames a stage and sets who does it, who signs it off and its wait. A DONE stage only takes a new
     * name; a new sign-off role clears a sign-off already given. {@code floor} and {@code afterStageId}
     * are ignored (use move to reorder).
     *
     * @throws ApiException PROJECT_COMPLETED; INVALID_STAGE_STATE if a DONE stage's gates would change;
     *                      INVALID_STAGE_ROLE; STAGE_NOT_FOUND
     */
    @Transactional
    public StageResponse edit(Long projectId, Long stageId, StageRequest request) {
        projects.getOrThrow(projectId).requireNotCompleted();
        requireWorkingRoles(request);
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        String name = request.name().trim();
        Changes changes = new Changes()
                .field("name", stage.getName(), name)
                .field("role", stage.getRole(), request.role())
                .field("sign-off", stage.getSignoffRole(), request.signoffRole())
                .field("wait days", stage.getWaitDays(), request.waitDays());
        String label = label(stage);
        stage.edit(name, request.role(), request.signoffRole(), request.waitDays());
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.UPDATED,
                changes.text() == null ? label : label + ": " + changes.text());
        return saved(stage);
    }

    /**
     * Takes a stage out of this site's plan (status SKIPPED; nothing is deleted, and a floor or type change
     * won't bring it back).
     *
     * @throws ApiException PROJECT_COMPLETED; INVALID_STAGE_STATE for HANDOVER (it completes the site);
     *                      STAGE_HAS_PROGRESS if started or done; STAGE_HAS_PAYMENT if a payment term
     *                      that isn't declined or withdrawn is tied to it; STAGE_NOT_FOUND
     */
    @Transactional
    public StageResponse skip(Long projectId, Long stageId) {
        projects.getOrThrow(projectId).requireNotCompleted();
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        if (HANDOVER.equals(stage.getStageCode())) {
            throw new ApiException(ErrorCode.INVALID_STAGE_STATE);
        }
        if (milestones.existsByStageIdAndStatusNotIn(stageId,
                List.of(MilestoneStatus.DECLINED, MilestoneStatus.WITHDRAWN))) {
            throw new ApiException(ErrorCode.STAGE_HAS_PAYMENT);
        }
        stage.skip();
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.SKIPPED, label(stage));
        return saved(stage);
    }

    /** Brings a skipped stage back as NOT_STARTED. @throws ApiException INVALID_STAGE_STATE if not skipped */
    @Transactional
    public StageResponse restore(Long projectId, Long stageId) {
        projects.getOrThrow(projectId).requireNotCompleted();
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        stage.restore();
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.RESTORED, label(stage));
        return saved(stage);
    }

    /**
     * Swaps a stage with the nearest stage above ({@code up}) or below it that isn't skipped. Moving the
     * first stage up or the last down does nothing.
     *
     * @throws ApiException PROJECT_COMPLETED; STAGE_AFTER_HANDOVER if HANDOVER would stop being last
     *                      (among stages not skipped); STAGE_NOT_FOUND
     */
    @Transactional
    public StageResponse move(Long projectId, Long stageId, boolean up) {
        projects.getOrThrow(projectId).requireNotCompleted();
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        List<ProjectStage> plan = new ArrayList<>(stages.findByProjectIdOrderBySeqAsc(projectId));
        int from = plan.indexOf(stage);
        int to = from;
        do {
            to += up ? -1 : 1;
        } while (to >= 0 && to < plan.size() && plan.get(to).getStatus() == StageStatus.SKIPPED);
        if (to < 0 || to >= plan.size()) {
            return saved(stage);
        }
        ProjectStage other = plan.get(to);
        if (HANDOVER.equals(stage.getStageCode()) || HANDOVER.equals(other.getStageCode())) {
            throw new ApiException(ErrorCode.STAGE_AFTER_HANDOVER);
        }
        plan.set(to, stage);
        plan.set(from, other);
        renumber(plan);
        audit.record(projectId, AuditTarget.STAGE, stageId, AuditAction.MOVED,
                label(stage) + (up ? " before " : " after ") + label(other));
        return saved(stage);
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

    /** The last stage of every plan; once DONE, the site is handed over. */
    private static final String HANDOVER = "HANDOVER";

    /** "SLAB floor 1", "Borewell" or "EXCAVATION", for audit details. */
    private static String label(ProjectStage stage) {
        String name = stage.getName() != null ? stage.getName() : stage.getStageCode();
        return name + (stage.getFloor() == null ? "" : " floor " + stage.getFloor());
    }

    /** A stage's work and sign-off go to people who work on the site. */
    private static void requireWorkingRoles(StageRequest request) {
        for (Role r : new Role[] {request.role(), request.signoffRole()}) {
            if (r == Role.VIEWER || r == Role.SUPPLIER) {
                throw new ApiException(ErrorCode.INVALID_STAGE_ROLE);
            }
        }
    }

    private static void renumber(List<ProjectStage> plan) {
        int seq = 1;
        for (ProjectStage stage : plan) {
            stage.renumber(seq++);
        }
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

    private List<StageTemplate> standard(ProjectType type) {
        return templates.findByProjectTypeAndOwnerUserIdIsNullOrderBySeqAsc(type);
    }

    private static int floorsOf(Project project) {
        return project.getFloors() == null ? 1 : project.getFloors();
    }

    /**
     * A site's plan as template rows, to copy it, save it or add floors from it. Once-per-site stages are
     * taken as they are; per-floor stages from the ground floor only. Standard per-floor codes keep their
     * standard floor cycle (so COLUMNS, SLAB stay interleaved floor by floor); a stage the site added on the
     * ground floor joins the cycle of the per-floor stage right before it, else starts its own. A stage
     * only on upper floors has no ground-floor copy and is left out (sync then leaves it alone).
     */
    private List<StageTemplate> patternOf(List<ProjectStage> plan, ProjectType type, Long owner, String name) {
        Map<String, Integer> standardCycles = new HashMap<>();
        for (StageTemplate t : standard(type)) {
            if (t.getFloorCycle() != null) {
                standardCycles.put(t.getStageCode(), t.getFloorCycle());
            }
        }
        List<StageTemplate> rows = new ArrayList<>();
        Integer previousCycle = null;
        int nextOwnCycle = 1000;
        int seq = 10;
        for (ProjectStage s : plan) {
            Integer cycle = null;
            if (s.getFloor() != null) {
                if (s.getFloor() != 0) {
                    previousCycle = null;
                    continue;
                }
                cycle = s.isCustom() ? null : standardCycles.get(s.getStageCode());
                if (cycle == null) {
                    cycle = previousCycle != null ? previousCycle : nextOwnCycle++;
                }
            }
            previousCycle = cycle;
            rows.add(new StageTemplate(type, s, seq, cycle, owner, name));
            seq += 10;
        }
        return rows;
    }

    /**
     * The stages a project should have, in order. A run of consecutive templates with the same
     * floor cycle repeats per floor, floor by floor (COLUMNS 0, SLAB 0, COLUMNS 1, SLAB 1...).
     */
    private static List<Slot> wantedSlots(List<StageTemplate> all, int floors) {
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
