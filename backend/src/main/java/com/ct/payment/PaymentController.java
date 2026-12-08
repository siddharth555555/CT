package com.ct.payment;

import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.RecordPaymentRequest;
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

    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PAYMENTS')")
    public List<PaymentResponse> list(@PathVariable @Positive Long projectId) {
        return paymentService.list(projectId);
    }
}
