package com.ct.stage;

import com.ct.common.BaseEntity;
import com.ct.project.Project;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;

/**
 * One stage of a project (e.g. SLAB_ROOF), created from the config template when the project starts.
 */
@Entity
@Table(name = "project_stage")
public class ProjectStage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(name = "stage_code", nullable = false, length = 40)
    private String stageCode;

    /** Position in the template, from 1. */
    @Column(name = "seq", nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StageStatus status = StageStatus.NOT_STARTED;

    @Column(name = "started_on")
    private LocalDate startedOn;

    @Column(name = "completed_on")
    private LocalDate completedOn;

    protected ProjectStage() {
        // for JPA
    }

    public ProjectStage(Project project, String stageCode, int seq) {
        this.project = project;
        this.stageCode = stageCode;
        this.seq = seq;
    }

    /**
     * Sets the status and keeps the dates consistent: IN_PROGRESS stamps startedOn, DONE stamps
     * completedOn (and startedOn if missing), NOT_STARTED clears both. Existing dates are kept.
     */
    public void changeStatus(StageStatus newStatus, LocalDate today) {
        this.status = newStatus;
        switch (newStatus) {
            case NOT_STARTED -> {
                startedOn = null;
                completedOn = null;
            }
            case IN_PROGRESS -> {
                if (startedOn == null) {
                    startedOn = today;
                }
                completedOn = null;
            }
            case DONE -> {
                if (startedOn == null) {
                    startedOn = today;
                }
                completedOn = today;
            }
        }
    }

    public Project getProject() {
        return project;
    }

    public String getStageCode() {
        return stageCode;
    }

    public int getSeq() {
        return seq;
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
}
