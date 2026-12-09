package com.ct.payment;

import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneRepository;
import com.ct.milestone.MilestoneStatus;
import com.ct.order.PurchaseOrder;
import com.ct.order.PurchaseOrderRepository;
import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.RecordPaymentRequest;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Payment ledger (roadmap F33): advances, part and final payments against orders and milestones.
 * Also works out what's paid and due for orders and milestones.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final ProjectRepository projects;
    private final PurchaseOrderRepository orders;
    private final MilestoneRepository milestones;
    private final ConfigService configService;

    public PaymentService(PaymentRepository payments, ProjectRepository projects, PurchaseOrderRepository orders,
                          MilestoneRepository milestones, ConfigService configService) {
        this.payments = payments;
        this.projects = projects;
        this.orders = orders;
        this.milestones = milestones;
        this.configService = configService;
    }

    /**
     * Records a payment against exactly one order or milestone of the project.
     * Refused if the order is rejected/cancelled, the milestone isn't agreed yet, or the amount is more
     * than the known balance.
     */
    @Transactional
    public PaymentResponse record(Long projectId, RecordPaymentRequest request) {
        if ((request.orderId() == null) == (request.milestoneId() == null)) {
            throw new ApiException(ErrorCode.INVALID_PAYMENT_TARGET);
        }
        Project project = projects.getOrThrow(projectId);
        String mode = Codes.require(request.mode(), configService.paymentModes(), ErrorCode.INVALID_PAYMENT_MODE);

        PurchaseOrder order = null;
        Milestone milestone = null;
        PaymentSummary summary;
        if (request.orderId() != null) {
            order = orders.getOrThrow(request.orderId(), projectId);
            if (!order.isPayable()) {
                throw new ApiException(ErrorCode.INVALID_ORDER_STATE);
            }
            summary = forOrder(order);
        } else {
            milestone = milestones.getOrThrow(request.milestoneId(), projectId);
            if (!milestone.isPayable()) {
                throw new ApiException(ErrorCode.INVALID_MILESTONE_STATE);
            }
            summary = forMilestone(milestone);
        }
        if (summary.balance() != null && request.amount().compareTo(summary.balance()) > 0) {
            throw new ApiException(ErrorCode.OVERPAYMENT);
        }

        LocalDate paidOn = request.paidOn() != null ? request.paidOn() : Dates.today();
        Payment payment = payments.save(new Payment(project, order, milestone, request.amount(), paidOn,
                mode, request.kind(), Text.trimToNull(request.reference()), Text.trimToNull(request.note())));
        payments.flush();
        return PaymentResponse.from(payment);
    }

    /** Whether anything was paid against a milestone (then its terms can't change). */
    @Transactional(readOnly = true)
    public boolean hasMilestonePayments(Long milestoneId) {
        return payments.existsByMilestoneId(milestoneId);
    }

    /** All payments of a project, newest first. */
    @Transactional(readOnly = true)
    public List<PaymentResponse> list(Long projectId) {
        return payments.findByProjectIdOrderByPaidOnDescIdDesc(projectId).stream()
                .map(PaymentResponse::from).toList();
    }

    /** Payments against one order, oldest first. */
    @Transactional(readOnly = true)
    public List<PaymentResponse> listForOrder(Long orderId) {
        return payments.findByOrderIdOrderByPaidOnAscIdAsc(orderId).stream().map(PaymentResponse::from).toList();
    }

    public PaymentSummary forOrder(PurchaseOrder order) {
        BigDecimal paid = sum(payments.findByOrderIdOrderByPaidOnAscIdAsc(order.getId()));
        return forOrder(order, paid);
    }

    public PaymentSummary forOrder(PurchaseOrder order, BigDecimal paid) {
        return PaymentSummary.of(order.total(), paid, order.hasDeliveries());
    }

    public PaymentSummary forMilestone(Milestone milestone, BigDecimal paid) {
        return PaymentSummary.of(milestone.getAmount(), paid, milestone.getStatus() == MilestoneStatus.APPROVED);
    }

    public PaymentSummary forMilestone(Milestone milestone) {
        return forMilestone(milestone, sum(payments.findByMilestoneIdOrderByPaidOnAscIdAsc(milestone.getId())));
    }

    /** Total paid per order id, for every order of the project (one query). */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> paidByOrder(Long projectId) {
        return paidBy(projectId, p -> p.getOrder() == null ? null : p.getOrder().getId());
    }

    /** Total paid per milestone id, for every milestone of the project (one query). */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> paidByMilestone(Long projectId) {
        return paidBy(projectId, p -> p.getMilestone() == null ? null : p.getMilestone().getId());
    }

    private Map<Long, BigDecimal> paidBy(Long projectId, Function<Payment, Long> key) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (Payment p : payments.findByProjectIdOrderByPaidOnDescIdDesc(projectId)) {
            Long id = key.apply(p);
            if (id != null) {
                totals.merge(id, p.getAmount(), BigDecimal::add);
            }
        }
        return totals;
    }

    private static BigDecimal sum(List<Payment> list) {
        return list.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
