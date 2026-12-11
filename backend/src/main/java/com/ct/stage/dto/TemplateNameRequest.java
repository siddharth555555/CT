package com.ct.stage.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A name for a saved stage plan template, e.g. "Duplex G+2". Unique per person. */
public record TemplateNameRequest(@NotBlank @Size(max = 80) String name) {
}
