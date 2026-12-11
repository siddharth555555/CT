package com.ct.agreement;

import com.ct.agreement.dto.AgreementRequest;
import com.ct.agreement.dto.AgreementResponse;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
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
 * Agreements (contracts) negotiated in rounds between the owner side and one service provider.
 * Whose turn it is, and who may withdraw, is checked in the service.
 */
@RestController
@RequestMapping("/projects/{projectId}/agreements")
public class AgreementController {

    private final AgreementService agreementService;

    public AgreementController(AgreementService agreementService) {
        this.agreementService = agreementService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public AgreementResponse propose(@PathVariable @Positive Long projectId,
                                     @Valid @RequestBody AgreementRequest request) {
        return agreementService.propose(projectId, request);
    }

    /**
     * Filtered, paged. {@code status} takes several values (comma-separated); {@code waiting=true}
     * keeps those waiting for the caller's answer; the date range is on when it was proposed.
     */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public PageResponse<AgreementResponse> list(@PathVariable @Positive Long projectId,
                                                @Valid @ModelAttribute ListParams params,
                                                @RequestParam(required = false) List<AgreementStatus> status,
                                                @RequestParam(required = false) @Positive Long partyUserId,
                                                @RequestParam(defaultValue = "false") boolean waiting) {
        return agreementService.list(projectId, params, status, partyUserId, waiting);
    }

    @GetMapping("/{agreementId}")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public AgreementResponse get(@PathVariable @Positive Long projectId, @PathVariable @Positive Long agreementId) {
        return agreementService.get(projectId, agreementId);
    }

    /** Every round, first to last. */
    @GetMapping("/{agreementId}/rounds")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<TermsRoundResponse> rounds(@PathVariable @Positive Long projectId,
                                           @PathVariable @Positive Long agreementId) {
        return agreementService.rounds(projectId, agreementId);
    }

    /** Sends changed terms back: the next round. */
    @PostMapping("/{agreementId}/counter")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public AgreementResponse counter(@PathVariable @Positive Long projectId, @PathVariable @Positive Long agreementId,
                                     @Valid @RequestBody AgreementRequest request) {
        return agreementService.counter(projectId, agreementId, request);
    }

    @PostMapping("/{agreementId}/accept")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public AgreementResponse accept(@PathVariable @Positive Long projectId, @PathVariable @Positive Long agreementId) {
        return agreementService.accept(projectId, agreementId);
    }

    @PostMapping("/{agreementId}/decline")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public AgreementResponse decline(@PathVariable @Positive Long projectId, @PathVariable @Positive Long agreementId,
                                     @Valid @RequestBody(required = false) NoteRequest request) {
        return agreementService.decline(projectId, agreementId, NoteRequest.of(request));
    }

    @PostMapping("/{agreementId}/withdraw")
    @PreAuthorize("@access.can(#projectId, 'PROPOSE_TERMS')")
    public AgreementResponse withdraw(@PathVariable @Positive Long projectId, @PathVariable @Positive Long agreementId,
                                      @Valid @RequestBody(required = false) NoteRequest request) {
        return agreementService.withdraw(projectId, agreementId, NoteRequest.of(request));
    }
}
