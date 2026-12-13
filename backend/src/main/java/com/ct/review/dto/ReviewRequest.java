package com.ct.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record ReviewRequest(@Min(1) @Max(5) int rating, @Size(max = 300) String comment) {
}
