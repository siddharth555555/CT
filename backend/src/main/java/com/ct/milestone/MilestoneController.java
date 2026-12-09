package com.ct.milestone;

import com.ct.milestone.dto.MilestoneNoteRequest;
import com.ct.milestone.dto.MilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
 * Payment milestones agreed between the owner and a service provider. Who may act on a given
 * milestone (owner side vs payee) is checked in the service.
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
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_MILESTONE')")
    public MilestoneResponse propose(@PathVariable @Positive Long projectId,
                                     @Valid @RequestBody MilestoneRequest request) {
        return milestoneService.propose(projectId, request);
    }

    @PutMapping("/{milestoneId}")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_MILESTONE')")
    public MilestoneResponse revise(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                    @Valid @RequestBody MilestoneRequest request) {
        return milestoneService.revise(projectId, milestoneId, request);
    }

    @PostMapping("/{milestoneId}/accept")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_MILESTONE')")
    public MilestoneResponse accept(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId) {
        return milestoneService.accept(projectId, milestoneId);
    }

    /** Body is optional: {"note": "..."}. */
    @PostMapping("/{milestoneId}/decline")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_MILESTONE')")
    public MilestoneResponse decline(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                     @Valid @RequestBody(required = false) MilestoneNoteRequest request) {
        return milestoneService.decline(projectId, milestoneId, request == null ? null : request.note());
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
        return milestoneService.request(projectId, milestoneId);
    }

    @PostMapping("/{milestoneId}/approve")
    @PreAuthorize("@access.can(#projectId, 'APPROVE_MILESTONE')")
    public MilestoneResponse approve(@PathVariable @Positive Long projectId,
                                     @PathVariable @Positive Long milestoneId) {
        return milestoneService.approve(projectId, milestoneId);
    }

    /** Body is optional: {"note": "..."}. */
    @PostMapping("/{milestoneId}/reject")
    @PreAuthorize("@access.can(#projectId, 'APPROVE_MILESTONE')")
    public MilestoneResponse reject(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                    @Valid @RequestBody(required = false) MilestoneNoteRequest request) {
        return milestoneService.reject(projectId, milestoneId, request == null ? null : request.note());
    }
}
