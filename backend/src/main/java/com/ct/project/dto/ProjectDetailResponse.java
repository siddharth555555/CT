package com.ct.project.dto;

import com.ct.project.ContractType;
import com.ct.project.Project;
import com.ct.project.ProjectStatus;
import com.ct.project.ProjectType;
import com.ct.rbac.Role;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

/**
 * A project's full details, for members with VIEW_PROJECT.
 *
 * @param myRole     the caller's role on this project
 * @param siteLead   the caller set the site up as its contractor (extra rights from config rbac.lead)
 * @param attributes display-only details, sorted by name
 * @param planName   what the stage plan was set up from ("Standard", a template's name, "Copy of <site>",
 *                   "Empty"); null for sites set up before templates
 */
public record ProjectDetailResponse(Long id, String name, Role myRole, boolean siteLead, ProjectType projectType,
                                    ContractType contractType, BigDecimal budget, BigDecimal contractValue,
                                    Integer floors, ProjectStatus status,
                                    LocalDate startDate, LocalDate targetEndDate, Map<String, String> attributes,
                                    String planName, Instant createdAt) {

    public static ProjectDetailResponse from(Project project, Role myRole, boolean siteLead) {
        return new ProjectDetailResponse(project.getId(), project.getName(), myRole, siteLead, project.getProjectType(),
                project.getContractType(), project.getBudget(), project.getContractValue(), project.getFloors(),
                project.getStatus(), project.getStartDate(),
                project.getTargetEndDate(), new TreeMap<>(project.getAttributes()), project.getPlanName(),
                project.getCreatedAt());
    }
}
