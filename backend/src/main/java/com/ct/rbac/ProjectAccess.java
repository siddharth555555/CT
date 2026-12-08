package com.ct.rbac;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.config.ConfigService;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.security.CurrentUser;
import com.ct.supplier.ProjectSupplierRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Project-level permission check, used on endpoints as
 * {@code @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")}.
 *
 * <ol>
 *   <li>Active member: their role's permissions apply.</li>
 *   <li>Otherwise, active supplier on the project: the SUPPLIER role's permissions apply.</li>
 *   <li>Neither: 404, so other projects' ids can't be probed.</li>
 * </ol>
 * Missing permission (per app_config) returns false, which becomes 403.
 */
@Component("access")
public class ProjectAccess {

    private final ProjectMemberRepository members;
    private final ProjectSupplierRepository suppliers;
    private final ConfigService configService;

    public ProjectAccess(ProjectMemberRepository members, ProjectSupplierRepository suppliers,
                         ConfigService configService) {
        this.members = members;
        this.suppliers = suppliers;
        this.configService = configService;
    }

    /**
     * @param permission a {@link Permission} name; a typo fails loudly rather than granting access
     */
    @Transactional(readOnly = true)
    public boolean can(Long projectId, String permission) {
        Permission required = Permission.valueOf(permission);
        Long userId = CurrentUser.id();
        Role role = members.findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, userId)
                .map(ProjectMember::getRole)
                .orElseGet(() -> {
                    if (suppliers.existsByProjectIdAndSupplierUserIdAndRemovedAtIsNull(projectId, userId)) {
                        return Role.SUPPLIER;
                    }
                    throw new ApiException(ErrorCode.PROJECT_NOT_FOUND);
                });
        return configService.permissionsFor(role).contains(required);
    }
}
