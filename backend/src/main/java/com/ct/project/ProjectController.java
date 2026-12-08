package com.ct.project;

import com.ct.project.ProjectDtos.AddMemberRequest;
import com.ct.project.ProjectDtos.CreateProjectRequest;
import com.ct.project.ProjectDtos.MemberResponse;
import com.ct.project.ProjectDtos.ProjectResponse;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectResponse create(@Valid @RequestBody CreateProjectRequest request) {
        return projectService.create(CurrentUser.id(), request.name());
    }

    @GetMapping
    public List<ProjectResponse> myProjects() {
        return projectService.listFor(CurrentUser.id());
    }

    @GetMapping("/{projectId}/members")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<MemberResponse> members(@PathVariable Long projectId) {
        return projectService.listMembers(projectId);
    }

    @PostMapping("/{projectId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")
    public MemberResponse addMember(@PathVariable Long projectId, @Valid @RequestBody AddMemberRequest request) {
        return projectService.addMember(projectId, request.phone(), request.name(), request.role());
    }

    @DeleteMapping("/{projectId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_MEMBERS')")
    public void removeMember(@PathVariable Long projectId, @PathVariable Long memberId) {
        projectService.removeMember(projectId, memberId);
    }
}
