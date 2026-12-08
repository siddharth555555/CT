package com.ct.project;

import com.ct.project.dto.AddMemberRequest;
import com.ct.project.dto.MemberResponse;
import com.ct.project.dto.ProjectDetailResponse;
import com.ct.project.dto.ProjectRequest;
import com.ct.project.dto.ProjectResponse;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Projects and members. Access per project is checked by {@link com.ct.rbac.ProjectAccess}:
 * non-members get 404, members without the permission get 403.
 */
@RestController
@RequestMapping("/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    /** Any logged-in user can create a project and becomes its owner. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDetailResponse create(@Valid @RequestBody ProjectRequest request) {
        return projectService.create(CurrentUser.id(), request);
    }

    /** The caller's projects, with their role on each. */
    @GetMapping
    public List<ProjectResponse> myProjects() {
        return projectService.listFor(CurrentUser.id());
    }

    @GetMapping("/{projectId}")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public ProjectDetailResponse details(@PathVariable @Positive Long projectId) {
        return projectService.details(projectId);
    }

    /** Replaces the project's details. Send the full set: omitted optional fields are cleared. */
    @PutMapping("/{projectId}")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public ProjectDetailResponse updateDetails(@PathVariable @Positive Long projectId,
                                               @Valid @RequestBody ProjectRequest request) {
        return projectService.updateDetails(projectId, request);
    }

    /** Starts the project: ACTIVE, start date (today if none), stages created from config. */
    @PostMapping("/{projectId}/start")
    @PreAuthorize("@access.can(#projectId, 'START_PROJECT')")
    public ProjectDetailResponse start(@PathVariable @Positive Long projectId) {
        return projectService.start(projectId);
    }

    @GetMapping("/{projectId}/members")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<MemberResponse> members(@PathVariable @Positive Long projectId) {
        return projectService.listMembers(projectId);
    }

    @PostMapping("/{projectId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")
    public MemberResponse addMember(@PathVariable @Positive Long projectId,
                                    @Valid @RequestBody AddMemberRequest request) {
        return projectService.addMember(projectId, request);
    }

    @DeleteMapping("/{projectId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")
    public void removeMember(@PathVariable @Positive Long projectId, @PathVariable @Positive Long memberId) {
        projectService.removeMember(projectId, memberId);
    }
}
