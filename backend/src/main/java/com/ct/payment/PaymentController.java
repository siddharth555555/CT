package com.ct.payment;

import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.RecordPaymentRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
 * Payment ledger of a project. Each order and milestone also shows its own paid / balance.
 */
@RestController
@RequestMapping("/projects/{projectId}/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'RECORD_PAYMENT')")
    public PaymentResponse record(@PathVariable @Positive Long projectId,
                                  @Valid @RequestBody RecordPaymentRequest request) {
        return paymentService.record(projectId, request);
    }

    /**
     * Filtered, paged ledger with the total of all matching payments in {@code sum}. The date range is
     * on the payment date; {@code mode} is a code from config payment.modes; {@code kind} takes several
     * values (comma-separated).
     */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PAYMENTS') or @access.can(#projectId, 'RECORD_PAYMENT')")
    public PageResponse<PaymentResponse> list(@PathVariable @Positive Long projectId,
                                              @Valid @ModelAttribute ListParams params,
                                              @RequestParam(required = false) @Size(max = 30) String mode,
                                              @RequestParam(required = false) List<PaymentKind> kind,
                                              @RequestParam(required = false) @Positive Long orderId,
                                              @RequestParam(required = false) @Positive Long milestoneId) {
        return paymentService.list(projectId, params, mode, kind, orderId, milestoneId);
    }
}
