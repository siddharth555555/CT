package com.ct.stage;

import com.ct.common.BaseEntity;
import com.ct.project.ProjectType;
import com.ct.rbac.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One stage of a plan template: either the standard plan for a project type (no owner; seeded by migration,
 * read-only in the app) or a person's own template, named {@link #templateName}, saved from one of their sites.
 *
 * <p>Templates sharing a {@link #floorCycle} repeat once per floor, interleaved by floor
 * (COLUMNS, SLAB on floor 0, then COLUMNS, SLAB on floor 1...). A {@link #skipped} row becomes a SKIPPED stage.
 * Rows built in memory (not saved) describe the plan a site already has, to add or drop floors from it.
 */
@Entity
@Table(name = "stage_template")
public class StageTemplate extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "project_type", nullable = false, length = 20)
    private ProjectType projectType;

    @Enumerated(EnumType.STRING)
    @Column(name = "phase", nullable = false, length = 20)
    private StagePhase phase;

    @Column(name = "stage_code", nullable = false, length = 40)
    private String stageCode;

    @Column(name = "seq", nullable = false)
    private int seq;

    /** Null = once per project; a number = once per floor, interleaved with others of the same number. */
    @Column(name = "floor_cycle")
    private Integer floorCycle;

    /** Who does the work (and may update the stage, besides the owner). */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    /** Who must sign off before the stage can be DONE; null = no sign-off. */
    @Enumerated(EnumType.STRING)
    @Column(name = "signoff_role", length = 30)
    private Role signoffRole;

    /** Days after the stage started before it can be DONE (e.g. slab curing). */
    @Column(name = "wait_days", nullable = false)
    private int waitDays;

    /** Whose template this is; null = the standard plan. */
    @Column(name = "owner_user_id")
    private Long ownerUserId;

    /** The owner's name for the template; null for the standard plan. */
    @Column(name = "template_name", length = 80)
    private String templateName;

    /** The stage's own name (added or renamed stages); null = the standard name for its code. */
    @Column(name = "name", length = 80)
    private String name;

    /** The stage was removed on the site this came from; a new site gets it as SKIPPED. */
    @Column(name = "skipped", nullable = false)
    private boolean skipped;

    protected StageTemplate() {
        // for JPA
    }

    /** A row of a plan: saved as someone's template when {@code ownerUserId} is set, else only used in memory. */
    StageTemplate(ProjectType projectType, ProjectStage stage, int seq, Integer floorCycle, Long ownerUserId,
                  String templateName) {
        this.projectType = projectType;
        this.phase = stage.getPhase();
        this.stageCode = stage.getStageCode();
        this.name = stage.getName();
        this.seq = seq;
        this.floorCycle = floorCycle;
        this.role = stage.getRole();
        this.signoffRole = stage.getSignoffRole();
        this.waitDays = stage.getWaitDays();
        this.skipped = stage.getStatus() == StageStatus.SKIPPED;
        this.ownerUserId = ownerUserId;
        this.templateName = templateName;
    }

    void rename(String newName) {
        this.templateName = newName;
    }

    public StagePhase getPhase() {
        return phase;
    }

    public String getStageCode() {
        return stageCode;
    }

    public String getName() {
        return name;
    }

    public boolean isSkipped() {
        return skipped;
    }

    public ProjectType getProjectType() {
        return projectType;
    }

    public String getTemplateName() {
        return templateName;
    }

    public Integer getFloorCycle() {
        return floorCycle;
    }

    public Role getRole() {
        return role;
    }

    public Role getSignoffRole() {
        return signoffRole;
    }

    public int getWaitDays() {
        return waitDays;
    }
}
