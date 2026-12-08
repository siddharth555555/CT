package com.ct.rbac;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.config.ConfigService;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Project-level permission check, used on endpoints as
 * {@code @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")}.
 *
 * <ul>
 *   <li>Caller is not an active member: 404, so other projects' ids can't be probed.</li>
 *   <li>Caller's role lacks the permission (per app_config): returns false, which becomes 403.</li>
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

    /**
     * @param permission a {@link Permission} name; a typo fails loudly rather than granting access
     */
    @Transactional(readOnly = true)
    public boolean can(Long projectId, String permission) {
        Permission required = Permission.valueOf(permission);
        ProjectMember membership = members
                .findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, CurrentUser.id())
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_NOT_FOUND));
        return configService.permissionsFor(membership.getRole()).contains(required);
    }
}
