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
 * One stage of the standard plan for a project type (seeded by migration, edited in the DB).
 *
 * <p>Templates sharing a {@link #floorCycle} repeat once per floor, interleaved by floor
 * (COLUMNS, SLAB on floor 0, then COLUMNS, SLAB on floor 1...). Read-only in the app.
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

    protected StageTemplate() {
        // for JPA
    }

    public StagePhase getPhase() {
        return phase;
    }

    public String getStageCode() {
        return stageCode;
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
