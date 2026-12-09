package com.ct.stage.dto;

import java.time.LocalDate;

/** Planned dates for a stage; both optional (null clears). */
public record StagePlanRequest(LocalDate plannedStart, LocalDate plannedEnd) {
}
