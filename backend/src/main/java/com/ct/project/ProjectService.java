package com.ct.project;

import com.ct.common.ApiException;
import com.ct.common.PhoneNumbers;
import com.ct.project.dto.AddMemberRequest;
import com.ct.project.dto.MemberResponse;
import com.ct.project.dto.ProjectResponse;
import com.ct.rbac.Role;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Projects and their members. Permission checks happen in the controller ({@code @PreAuthorize});
 * this class enforces the business rules.
 */
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final AppUserRepository users;

    public ProjectService(ProjectRepository projects, ProjectMemberRepository members, AppUserRepository users) {
        this.projects = projects;
        this.members = members;
        this.users = users;
    }

    /** Creates a project; the creator becomes its OWNER. */
    @Transactional
    public ProjectResponse create(Long creatorId, String name) {
        AppUser creator = users.findById(creatorId)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        Project project = projects.save(new Project(name.trim()));
        return ProjectResponse.from(members.save(new ProjectMember(project, creator, Role.OWNER)));
    }

    /** Projects where the user is an active member, oldest first. */
    @Transactional(readOnly = true)
    public List<ProjectResponse> listFor(Long userId) {
        return members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                .map(ProjectResponse::from)
                .toList();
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
     */
    @Transactional
    public MemberResponse addMember(Long projectId, AddMemberRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        Project project = projects.findById(projectId)
                .orElseThrow(() -> ApiException.notFound("Project not found"));
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, trimToNull(request.name()))));

        ProjectMember member = members.findByProjectIdAndUserId(projectId, user.getId())
                .map(existing -> {
                    if (existing.isActive()) {
                        throw ApiException.conflict("This person is already a member of the project");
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
                .orElseThrow(() -> ApiException.notFound("Member not found"));
        if (member.getRole() == Role.OWNER
                && members.countByProjectIdAndRoleAndRemovedAtIsNull(projectId, Role.OWNER) <= 1) {
            throw ApiException.conflict("A project must keep at least one owner");
        }
        member.remove();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
