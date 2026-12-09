package com.ct.milestone;

import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.milestone.dto.MilestoneRequest;
import com.ct.milestone.dto.MilestoneResponse;
import com.ct.terms.dto.NoteRequest;
import com.ct.terms.dto.TermsRoundResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Payment milestones negotiated between the owner and a service provider. Who may act on a given
 * milestone (owner side vs payee, whose turn it is) is checked in the service.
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
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public MilestoneResponse propose(@PathVariable @Positive Long projectId,
                                     @Valid @RequestBody MilestoneRequest request) {
        return milestoneService.propose(projectId, request);
    }

    /** Sends changed terms back: the next round. */
    @PostMapping("/{milestoneId}/counter")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public MilestoneResponse counter(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                     @Valid @RequestBody MilestoneRequest request) {
        return milestoneService.counter(projectId, milestoneId, request);
    }

    @PostMapping("/{milestoneId}/accept")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public MilestoneResponse accept(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId) {
        return milestoneService.accept(projectId, milestoneId);
    }

    @PostMapping("/{milestoneId}/decline")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public MilestoneResponse decline(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                     @Valid @RequestBody(required = false) NoteRequest request) {
        return milestoneService.decline(projectId, milestoneId, NoteRequest.of(request));
    }

    @PostMapping("/{milestoneId}/withdraw")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public MilestoneResponse withdraw(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                      @Valid @RequestBody(required = false) NoteRequest request) {
        return milestoneService.withdraw(projectId, milestoneId, NoteRequest.of(request));
    }

    /**
     * Filtered, paged. {@code status} takes several values (comma-separated); {@code waiting=true}
     * keeps those waiting for the caller's answer; the date range is on when it was proposed.
     */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public PageResponse<MilestoneResponse> list(@PathVariable @Positive Long projectId,
                                                @Valid @ModelAttribute ListParams params,
                                                @RequestParam(required = false) List<MilestoneStatus> status,
                                                @RequestParam(required = false) @Positive Long payeeUserId,
                                                @RequestParam(defaultValue = "false") boolean waiting) {
        return milestoneService.list(projectId, params, status, payeeUserId, waiting);
    }

    @GetMapping("/{milestoneId}")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public MilestoneResponse get(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId) {
        return milestoneService.get(projectId, milestoneId);
    }

    /** Every round, first to last. */
    @GetMapping("/{milestoneId}/rounds")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<TermsRoundResponse> rounds(@PathVariable @Positive Long projectId,
                                           @PathVariable @Positive Long milestoneId) {
        return milestoneService.rounds(projectId, milestoneId);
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

    @PostMapping("/{milestoneId}/reject")
    @PreAuthorize("@access.can(#projectId, 'APPROVE_MILESTONE')")
    public MilestoneResponse reject(@PathVariable @Positive Long projectId, @PathVariable @Positive Long milestoneId,
                                    @Valid @RequestBody(required = false) NoteRequest request) {
        return milestoneService.reject(projectId, milestoneId, NoteRequest.of(request));
    }
}
