package com.ct.payment;

import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.order.OrderService;
import com.ct.order.dto.OrderResponse;
import com.ct.payment.dto.AnswerRequest;
import com.ct.payment.dto.OpeningBalanceRequest;
import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.ReceiptRequest;
import com.ct.payment.dto.ReceiptResponse;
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
@RequestMapping("/projects/{projectId}")
public class PaymentController {

    private final PaymentService paymentService;
    private final OrderService orderService;

    public PaymentController(PaymentService paymentService, OrderService orderService) {
        this.paymentService = paymentService;
        this.orderService = orderService;
    }

    /** The order's supplier says they got this payment. It then counts in balances. */
    @PostMapping("/payments/{paymentId}/confirm")
    @PreAuthorize("@access.can(#projectId, 'RESPOND_ORDER')")
    public PaymentResponse confirm(@PathVariable @Positive Long projectId, @PathVariable @Positive Long paymentId,
                                   @Valid @RequestBody(required = false) AnswerRequest request) {
        return paymentService.answer(projectId, paymentId, AckStatus.CONFIRMED, request == null ? null : request.note());
    }

    /** The order's supplier says this payment didn't reach them; the payer is told. */
    @PostMapping("/payments/{paymentId}/not-received")
    @PreAuthorize("@access.can(#projectId, 'RESPOND_ORDER')")
    public PaymentResponse notReceived(@PathVariable @Positive Long projectId,
                                       @PathVariable @Positive Long paymentId,
                                       @Valid @RequestBody(required = false) AnswerRequest request) {
        return paymentService.answer(projectId, paymentId, AckStatus.NOT_RECEIVED,
                request == null ? null : request.note());
    }

    /** The order's supplier enters money they got that the site hasn't recorded. */
    @PostMapping("/orders/{orderId}/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'RESPOND_ORDER')")
    public ReceiptResponse addReceipt(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                      @Valid @RequestBody ReceiptRequest request) {
        return paymentService.addReceipt(projectId, orderId, request);
    }

    /** Supplier entries: the paying side's own orders, or a supplier's own. */
    @GetMapping("/receipts")
    @PreAuthorize("@access.can(#projectId, 'VIEW_ORDERS')")
    public List<ReceiptResponse> receipts(@PathVariable @Positive Long projectId,
                                          @RequestParam(required = false) ReceiptStatus status,
                                          @RequestParam(required = false) @Positive Long orderId) {
        return paymentService.receipts(projectId, status, orderId);
    }

    @PostMapping("/receipts/{receiptId}/confirm")
    @PreAuthorize("@access.can(#projectId, 'RECORD_PAYMENT')")
    public ReceiptResponse confirmReceipt(@PathVariable @Positive Long projectId,
                                          @PathVariable @Positive Long receiptId) {
        return paymentService.decideReceipt(projectId, receiptId, true, null);
    }

    @PostMapping("/receipts/{receiptId}/reject")
    @PreAuthorize("@access.can(#projectId, 'RECORD_PAYMENT')")
    public ReceiptResponse rejectReceipt(@PathVariable @Positive Long projectId,
                                         @PathVariable @Positive Long receiptId,
                                         @Valid @RequestBody(required = false) AnswerRequest request) {
        return paymentService.decideReceipt(projectId, receiptId, false, request == null ? null : request.note());
    }

    /** What the firm already owed this dealer before CT; counts for balances and lump sums only. */
    @PostMapping("/suppliers/{supplierId}/opening-balance")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'RECORD_PAYMENT') and @access.can(#projectId, 'PLACE_ORDER')")
    public OrderResponse openingBalance(@PathVariable @Positive Long projectId,
                                        @PathVariable @Positive Long supplierId,
                                        @Valid @RequestBody OpeningBalanceRequest request) {
        return orderService.openingBalance(projectId, supplierId, request.amount(), request.note());
    }

    @PostMapping("/payments")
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
    @GetMapping("/payments")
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
