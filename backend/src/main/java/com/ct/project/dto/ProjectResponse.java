package com.ct.project.dto;

import com.ct.project.ProjectMember;
import com.ct.rbac.Role;

/**
 * A project as seen by one member.
 *
 * @param myRole the caller's role on this project
 */
public record ProjectResponse(Long id, String name, Role myRole) {

    public static ProjectResponse from(ProjectMember membership) {
        return new ProjectResponse(membership.getProject().getId(), membership.getProject().getName(),
                membership.getRole());
    }
}
