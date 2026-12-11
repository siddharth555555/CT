package com.ct.project.dto;

import com.ct.project.Project;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectStatus;
import com.ct.project.ProjectType;
import com.ct.rbac.Role;

/**
 * A project in the caller's project list.
 *
 * @param myRole      the caller's role on this project (SUPPLIER if they supply to it)
 * @param siteLead    the caller set the site up as its contractor (extra rights from config rbac.lead)
 * @param projectType null for suppliers, who see the name only
 * @param status      null for suppliers, who see the name only
 */
public record ProjectResponse(Long id, String name, Role myRole, boolean siteLead, ProjectType projectType,
                              ProjectStatus status) {

    public static ProjectResponse from(ProjectMember membership) {
        Project project = membership.getProject();
        return new ProjectResponse(project.getId(), project.getName(), membership.getRole(),
                membership.isSiteLead(), project.getProjectType(), project.getStatus());
    }

    public static ProjectResponse forSupplier(Project project) {
        return new ProjectResponse(project.getId(), project.getName(), Role.SUPPLIER, false, null, null);
    }
}
