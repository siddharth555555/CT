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

import java.util.Optional;

/**
 * Project-level permission check, used on endpoints as
 * {@code @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")}.
 *
 * <ol>
 *   <li>Active member: their role's permissions apply, plus those in config key rbac.lead if they set
 *       the site up as its lead (a contractor who created it).</li>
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
        return has(projectId, Permission.valueOf(permission));
    }

    /** Same check as {@link #can}, for use inside services (e.g. to decide what to show). */
    @Transactional(readOnly = true)
    public boolean has(Long projectId, Permission permission) {
        Optional<ProjectMember> member = member(projectId);
        Role role = member.map(ProjectMember::getRole).orElseGet(() -> supplierRole(projectId));
        return configService.permissionsFor(role).contains(permission)
                || (member.isPresent() && member.get().isSiteLead()
                && configService.leadPermissions().contains(permission));
    }

    /**
     * The caller's role on a project: their member role, else SUPPLIER if they're a linked supplier.
     *
     * @throws ApiException PROJECT_NOT_FOUND if neither
     */
    @Transactional(readOnly = true)
    public Role roleOf(Long projectId) {
        return member(projectId).map(ProjectMember::getRole).orElseGet(() -> supplierRole(projectId));
    }

    /** Whether the caller is the site lead (see {@link ProjectMember#isSiteLead()}). */
    @Transactional(readOnly = true)
    public boolean isSiteLead(Long projectId) {
        return member(projectId).map(ProjectMember::isSiteLead).orElse(false);
    }

    private Optional<ProjectMember> member(Long projectId) {
        return members.findByProjectIdAndUserIdAndRemovedAtIsNull(projectId, CurrentUser.id());
    }

    /** SUPPLIER for a linked supplier; otherwise the project is hidden (404). */
    private Role supplierRole(Long projectId) {
        if (suppliers.existsByProjectIdAndSupplierUserIdAndRemovedAtIsNull(projectId, CurrentUser.id())) {
            return Role.SUPPLIER;
        }
        throw new ApiException(ErrorCode.PROJECT_NOT_FOUND);
    }
}
