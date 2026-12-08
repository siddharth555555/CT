package com.ct.project;

import com.ct.common.ApiException;
import com.ct.common.PhoneNumbers;
import com.ct.rbac.Role;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
    public ProjectDtos.ProjectResponse create(Long creatorId, String name) {
        AppUser creator = users.findById(creatorId)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        Project project = projects.save(new Project(name.trim()));
        members.save(new ProjectMember(project, creator, Role.OWNER));
        return new ProjectDtos.ProjectResponse(project.getId(), project.getName(), Role.OWNER);
    }

    /** Projects where the user is an active member, with their role on each. */
    @Transactional(readOnly = true)
    public List<ProjectDtos.ProjectResponse> listFor(Long userId) {
        return members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                .map(m -> new ProjectDtos.ProjectResponse(m.getProject().getId(), m.getProject().getName(), m.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ProjectDtos.MemberResponse> listMembers(Long projectId) {
        return members.findByProjectIdAndRemovedAtIsNullOrderByIdAsc(projectId).stream()
                .map(ProjectDtos.MemberResponse::from)
                .toList();
    }

    /**
     * Adds someone by phone. Creates the user if the number is new; brings back a removed member.
     */
    @Transactional
    public ProjectDtos.MemberResponse addMember(Long projectId, String rawPhone, String name, Role role) {
        String phone = PhoneNumbers.normalize(rawPhone);
        Project project = projects.findById(projectId)
                .orElseThrow(() -> ApiException.notFound("Project not found"));
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, blankToNull(name))));

        ProjectMember member = members.findByProjectIdAndUserId(projectId, user.getId())
                .map(existing -> {
                    if (existing.isActive()) {
                        throw ApiException.conflict("This person is already a member of the project");
                    }
                    existing.reactivate(role);
                    return existing;
                })
                .orElseGet(() -> members.save(new ProjectMember(project, user, role)));
        members.flush();
        return ProjectDtos.MemberResponse.from(member);
    }

    /** Removes a member (keeps their history). The last owner cannot be removed. */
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

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
