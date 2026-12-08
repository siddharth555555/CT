package com.ct.milestone.dto;

import jakarta.validation.constraints.Size;

/** @param note optional reason shown to the contractor */
public record RejectMilestoneRequest(@Size(max = 500) String note) {
}
