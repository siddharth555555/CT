package com.ct.project;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.project.dto.AddMemberRequest;
import com.ct.project.dto.MemberResponse;
import com.ct.project.dto.ProjectResponse;
import com.ct.rbac.Role;
import com.ct.supplier.ProjectSupplierRepository;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Projects and their members. Permission checks happen in the controller ({@code @PreAuthorize});
 * this class enforces the business rules.
 */
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final AppUserRepository users;
    private final ProjectSupplierRepository suppliers;

    public ProjectService(ProjectRepository projects, ProjectMemberRepository members, AppUserRepository users,
                          ProjectSupplierRepository suppliers) {
        this.projects = projects;
        this.members = members;
        this.users = users;
        this.suppliers = suppliers;
    }

    /** Creates a project; the creator becomes its OWNER. */
    @Transactional
    public ProjectResponse create(Long creatorId, String name) {
        AppUser creator = users.findById(creatorId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        Project project = projects.save(new Project(name.trim()));
        return ProjectResponse.from(members.save(new ProjectMember(project, creator, Role.OWNER)));
    }

    /**
     * The user's projects: first where they're an active member, then where they're an active supplier
     * (role SUPPLIER). If they're both on one project, the member role wins.
     */
    @Transactional(readOnly = true)
    public List<ProjectResponse> listFor(Long userId) {
        List<ProjectResponse> result = new ArrayList<>(
                members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                        .map(ProjectResponse::from)
                        .toList());
        Set<Long> memberOf = result.stream().map(ProjectResponse::id).collect(Collectors.toSet());
        suppliers.findBySupplierUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                .filter(link -> !memberOf.contains(link.getProject().getId()))
                .map(link -> ProjectResponse.forSupplier(link.getProject()))
                .forEach(result::add);
        return result;
    }

    /** Active members of a project, oldest first. */
    @Transactional(readOnly = true)
    public List<MemberResponse> listMembers(Long projectId) {
        return members.findByProjectIdAndRemovedAtIsNullOrderByIdAsc(projectId).stream()
                .map(MemberResponse::from)
                .toList();
    }

    /**
     * Adds a person by phone. Creates the user if the number is new.
     * A previously removed member is brought back with the new role; an active one is a 409.
     * SUPPLIER is not a member role: suppliers are added through the suppliers endpoint.
     */
    @Transactional
    public MemberResponse addMember(Long projectId, AddMemberRequest request) {
        if (request.role() == Role.SUPPLIER) {
            throw new ApiException(ErrorCode.INVALID_ROLE);
        }
        String phone = PhoneNumbers.normalize(request.phone());
        Project project = projects.findById(projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_NOT_FOUND));
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, trimToNull(request.name()))));

        ProjectMember member = members.findByProjectIdAndUserId(projectId, user.getId())
                .map(existing -> {
                    if (existing.isActive()) {
                        throw new ApiException(ErrorCode.ALREADY_MEMBER);
                    }
                    existing.reactivate(request.role());
                    return existing;
                })
                .orElseGet(() -> members.save(new ProjectMember(project, user, request.role())));

        // Write now so createdAt/version are filled in the response.
        members.flush();
        return MemberResponse.from(member);
    }

    /** Removes a member but keeps their row and history. A project always keeps at least one owner. */
    @Transactional
    public void removeMember(Long projectId, Long memberId) {
        ProjectMember member = members.findByIdAndProjectId(memberId, projectId)
                .filter(ProjectMember::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.MEMBER_NOT_FOUND));
        if (member.getRole() == Role.OWNER
                && members.countByProjectIdAndRoleAndRemovedAtIsNull(projectId, Role.OWNER) <= 1) {
            throw new ApiException(ErrorCode.LAST_OWNER);
        }
        member.remove();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
