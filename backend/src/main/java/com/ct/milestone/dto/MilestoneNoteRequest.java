package com.ct.milestone.dto;

import jakarta.validation.constraints.Size;

/** @param note optional reason for a decline or a rejection */
public record MilestoneNoteRequest(@Size(max = 500) String note) {
}
