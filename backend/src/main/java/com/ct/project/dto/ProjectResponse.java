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
 * @param projectType null for suppliers, who see the name only
 * @param status      null for suppliers, who see the name only
 */
public record ProjectResponse(Long id, String name, Role myRole, ProjectType projectType, ProjectStatus status) {

    public static ProjectResponse from(ProjectMember membership) {
        Project project = membership.getProject();
        return new ProjectResponse(project.getId(), project.getName(), membership.getRole(),
                project.getProjectType(), project.getStatus());
    }

    public static ProjectResponse forSupplier(Project project) {
        return new ProjectResponse(project.getId(), project.getName(), Role.SUPPLIER, null, null);
    }
}
