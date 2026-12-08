package com.ct.rbac;

import com.ct.common.ApiException;
import com.ct.config.ConfigService;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Project-level access checks, used in controllers as
 * {@code @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")}.
 *
 * <ul>
 *   <li>Not an active member: 404, so other projects' ids can't be probed.</li>
 *   <li>Member without the permission: false, which Spring turns into 403.</li>
 * </ul>
 */
@Component("access")
public class ProjectAccess {

    private final ProjectMemberRepository members;
    private final ConfigService configService;

    public ProjectAccess(ProjectMemberRepository members, ConfigService configService) {
        this.members = members;
        this.configService = configService;
    }

    @Transactional(readOnly = true)
    public boolean can(Long projectId, String permission) {
        Permission required = Permission.valueOf(permission);
        ProjectMember membership = members
                .findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, CurrentUser.id())
                .orElseThrow(() -> ApiException.notFound("Project not found"));
        return configService.current().permissionsFor(membership.getRole()).contains(required);
    }
}
