package com.ct.stage.dto;

import com.ct.stage.ProjectStage;
import com.ct.stage.StageStatus;

import java.time.LocalDate;

public record StageResponse(Long id, String stageCode, int seq, StageStatus status, LocalDate startedOn,
                            LocalDate completedOn) {

    public static StageResponse from(ProjectStage stage) {
        return new StageResponse(stage.getId(), stage.getStageCode(), stage.getSeq(), stage.getStatus(),
                stage.getStartedOn(), stage.getCompletedOn());
    }
}
