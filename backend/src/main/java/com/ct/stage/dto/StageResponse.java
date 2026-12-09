package com.ct.stage.dto;

import com.ct.rbac.Role;
import com.ct.stage.ProjectStage;
import com.ct.stage.StagePhase;
import com.ct.stage.StageStatus;

import java.time.Instant;
import java.time.LocalDate;

/**
 * @param floor       0 = ground; null for once-per-project stages
 * @param role        who does the work
 * @param signoffRole who must sign off before DONE; null = none
 * @param waitDays    days after start before DONE is allowed (e.g. curing)
 */
public record StageResponse(Long id, StagePhase phase, String stageCode, Integer floor, int seq, Role role,
                            Role signoffRole, int waitDays, StageStatus status, LocalDate startedOn,
                            LocalDate completedOn, LocalDate plannedStart, LocalDate plannedEnd,
                            Long signedOffBy, Instant signedOffAt) {

    public static StageResponse from(ProjectStage s) {
        return new StageResponse(s.getId(), s.getPhase(), s.getStageCode(), s.getFloor(), s.getSeq(), s.getRole(),
                s.getSignoffRole(), s.getWaitDays(), s.getStatus(), s.getStartedOn(), s.getCompletedOn(),
                s.getPlannedStart(), s.getPlannedEnd(), s.getSignedOffBy(), s.getSignedOffAt());
    }
}
