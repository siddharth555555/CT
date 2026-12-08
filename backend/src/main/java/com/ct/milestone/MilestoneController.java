package com.ct.milestone;

import com.ct.milestone.dto.CreateMilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import com.ct.milestone.dto.RejectMilestoneRequest;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Payment milestones: owner sets them, contractor requests payment, owner approves or rejects.
 */
@RestController
@RequestMapping("/projects/{projectId}/milestones")
public class MilestoneController {

    private final MilestoneService milestoneService;

    public MilestoneController(MilestoneService milestoneService) {
        this.milestoneService = milestoneService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'MANAGE_MILESTONES')")
    public MilestoneResponse create(@PathVariable @Positive Long projectId,
                                    @Valid @RequestBody CreateMilestoneRequest request) {
        return milestoneService.create(projectId, request);
    }

    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<MilestoneResponse> list(@PathVariable @Positive Long projectId) {
        return milestoneService.list(projectId);
    }

    @PostMapping("/{milestoneId}/request")
    @PreAuthorize("@access.can(#projectId, 'REQUEST_MILESTONE')")
    public MilestoneResponse request(@PathVariable @Positive Long projectId,
                                     @PathVariable @Positive Long milestoneId) {
        return milestoneService.request(projectId, milestoneId, CurrentUser.id());
    }

    @PostMapping("/{milestoneId}/approve")
    @PreAuthorize("@access.can(#projectId, 'APPROVE_MILESTONE')")
    public MilestoneResponse approve(@PathVariable @Positive Long projectId,
                                     @PathVariable @Positive Long milestoneId) {
        return milestoneService.approve(projectId, milestoneId, CurrentUser.id());
    }

    /** Body is optional: {"note": "..."}. */
    @PostMapping("/{milestoneId}/reject")
    @PreAuthorize("@access.can(#projectId, 'APPROVE_MILESTONE')")
    public MilestoneResponse reject(@PathVariable @Positive Long projectId,
                                    @PathVariable @Positive Long milestoneId,
                                    @Valid @RequestBody(required = false) RejectMilestoneRequest request) {
        return milestoneService.reject(projectId, milestoneId, CurrentUser.id(),
                request == null ? null : request.note());
    }
}
