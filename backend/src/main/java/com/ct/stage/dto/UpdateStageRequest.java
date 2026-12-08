package com.ct.stage.dto;

import com.ct.stage.StageStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStageRequest(@NotNull StageStatus status) {
}
