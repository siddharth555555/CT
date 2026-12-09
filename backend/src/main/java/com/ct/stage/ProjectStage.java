package com.ct.stage;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import com.ct.project.Project;
import com.ct.rbac.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One stage of a project's plan, copied from a {@link StageTemplate} when the plan is built.
 * Per-floor stages carry their floor (0 = ground).
 *
 * <p>Gates before DONE: a sign-off by {@link #signoffRole} if set, and {@link #waitDays} since it started.
 */
@Entity
@Table(name = "project_stage")
public class ProjectStage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Enumerated(EnumType.STRING)
    @Column(name = "phase", nullable = false, length = 20)
    private StagePhase phase;

    @Column(name = "stage_code", nullable = false, length = 40)
    private String stageCode;

    /** 0 = ground floor; null for stages done once per project. */
    @Column(name = "floor")
    private Integer floor;

    /** Position in the plan, from 1. Renumbered when floors change. */
    @Column(name = "seq", nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "signoff_role", length = 30)
    private Role signoffRole;

    @Column(name = "wait_days", nullable = false)
    private int waitDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StageStatus status = StageStatus.NOT_STARTED;

    @Column(name = "started_on")
    private LocalDate startedOn;

    @Column(name = "completed_on")
    private LocalDate completedOn;

    @Column(name = "planned_start")
    private LocalDate plannedStart;

    @Column(name = "planned_end")
    private LocalDate plannedEnd;

    @Column(name = "signed_off_by")
    private Long signedOffBy;

    @Column(name = "signed_off_at")
    private Instant signedOffAt;

    protected ProjectStage() {
        // for JPA
    }

    public ProjectStage(Project project, StageTemplate template, Integer floor, int seq) {
        this.project = project;
        this.phase = template.getPhase();
        this.stageCode = template.getStageCode();
        this.floor = floor;
        this.seq = seq;
        this.role = template.getRole();
        this.signoffRole = template.getSignoffRole();
        this.waitDays = template.getWaitDays();
    }

    /**
     * Sets the status and keeps dates consistent: IN_PROGRESS stamps startedOn, DONE stamps completedOn
     * (and startedOn if missing), NOT_STARTED clears dates and any sign-off.
     *
     * @throws ApiException STAGE_SIGNOFF_REQUIRED or STAGE_WAIT_PENDING when a DONE gate isn't met
     */
    public void changeStatus(StageStatus newStatus, LocalDate today) {
        switch (newStatus) {
            case NOT_STARTED -> {
                startedOn = null;
                completedOn = null;
                signedOffBy = null;
                signedOffAt = null;
            }
            case IN_PROGRESS -> {
                if (startedOn == null) {
                    startedOn = today;
                }
                completedOn = null;
            }
            case DONE -> {
                if (signoffRole != null && signedOffAt == null) {
                    throw new ApiException(ErrorCode.STAGE_SIGNOFF_REQUIRED);
                }
                LocalDate started = startedOn != null ? startedOn : today;
                if (started.plusDays(waitDays).isAfter(today)) {
                    throw new ApiException(ErrorCode.STAGE_WAIT_PENDING);
                }
                startedOn = started;
                completedOn = today;
            }
        }
        this.status = newStatus;
    }

    /** Records the sign-off. Only while IN_PROGRESS (e.g. reinforcement checked before the pour). */
    public void signOff(Long userId) {
        if (status != StageStatus.IN_PROGRESS) {
            throw new ApiException(ErrorCode.INVALID_STAGE_STATE);
        }
        signedOffBy = userId;
        signedOffAt = Instant.now();
    }

    public void plan(LocalDate start, LocalDate end) {
        this.plannedStart = start;
        this.plannedEnd = end;
    }

    void renumber(int seq) {
        this.seq = seq;
    }

    public Project getProject() {
        return project;
    }

    public StagePhase getPhase() {
        return phase;
    }

    public String getStageCode() {
        return stageCode;
    }

    public Integer getFloor() {
        return floor;
    }

    public int getSeq() {
        return seq;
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

    public StageStatus getStatus() {
        return status;
    }

    public LocalDate getStartedOn() {
        return startedOn;
    }

    public LocalDate getCompletedOn() {
        return completedOn;
    }

    public LocalDate getPlannedStart() {
        return plannedStart;
    }

    public LocalDate getPlannedEnd() {
        return plannedEnd;
    }

    public Long getSignedOffBy() {
        return signedOffBy;
    }

    public Instant getSignedOffAt() {
        return signedOffAt;
    }
}
