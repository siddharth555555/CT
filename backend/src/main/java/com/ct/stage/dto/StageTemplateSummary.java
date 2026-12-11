package com.ct.stage.dto;

import com.ct.project.ProjectType;

/**
 * One of the caller's saved stage plan templates.
 *
 * @param projectType the type of the site it was saved from
 * @param stages      how many rows it has (per-floor stages count once)
 */
public record StageTemplateSummary(String name, ProjectType projectType, long stages) {
}
