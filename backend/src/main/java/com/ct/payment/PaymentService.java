package com.ct.payment;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.milestone.Milestone;
import com.ct.milestone.MilestoneRepository;
import com.ct.milestone.MilestoneStatus;
import com.ct.order.Buyer;
import com.ct.order.PurchaseOrder;
import com.ct.order.PurchaseOrderRepository;
import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.RecordPaymentRequest;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import com.ct.security.CurrentUser;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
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
    private final EntityManager entityManager;
    private final AuditLog audit;
    private final MoneyAccess money;

    public PaymentService(PaymentRepository payments, ProjectRepository projects, PurchaseOrderRepository orders,
                          MilestoneRepository milestones, ConfigService configService, EntityManager entityManager,
                          AuditLog audit, MoneyAccess money) {
        this.audit = audit;
        this.money = money;
        this.payments = payments;
        this.projects = projects;
        this.orders = orders;
        this.milestones = milestones;
        this.configService = configService;
        this.entityManager = entityManager;
    }

    /**
     * Records a payment against exactly one order or milestone of the project.
     * Refused if the order is rejected/cancelled, the milestone isn't agreed yet, or the amount is more
     * than the known balance. Only the side that buys an order pays it; payment terms are paid by the
     * owner side, and their payee may record what he received (see {@link MoneyAccess}).
     *
     * @throws ApiException ACCESS_DENIED for an order or payment terms that aren't the caller's to pay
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
            if (!money.pays(projectId, order)) {
                throw new ApiException(ErrorCode.ACCESS_DENIED);
            }
            if (!order.isPayable()) {
                throw new ApiException(ErrorCode.INVALID_ORDER_STATE);
            }
            summary = forOrder(order);
        } else {
            milestone = milestones.getOrThrow(request.milestoneId(), projectId);
            if (!money.handles(projectId, milestone)) {
                throw new ApiException(ErrorCode.ACCESS_DENIED);
            }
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
        audit.record(projectId, AuditTarget.PAYMENT, payment.getId(), AuditAction.RECORDED,
                request.amount().stripTrailingZeros().toPlainString() + " " + mode + " " + request.kind()
                        + (order != null ? " for order " + order.getId() : " for milestone " + milestone.getId())
                        + (payment.getReference() != null ? ", ref " + payment.getReference() : ""));
        payments.flush();
        return PaymentResponse.from(payment);
    }

    /**
     * Filtered page of the ledger, newest payment date first by default, with the total of every
     * matching payment. Search matches reference, note and the order number; the date range is on the
     * payment date. Each side sees only its own money: the owner side its orders and all payment terms,
     * the contractor his own orders and the payment terms he is paid on.
     */
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> list(Long projectId, ListParams params, String mode, List<PaymentKind> kinds,
                                              Long orderId, Long milestoneId) {
        String text = params.text();
        String modeCode = mode == null ? null : Codes.require(mode, configService.paymentModes(),
                ErrorCode.INVALID_PAYMENT_MODE);
        Buyer side = money.side(projectId);
        if (side == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        Long me = CurrentUser.id();
        Specification<Payment> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("project").get("id"), projectId));
            Join<Payment, PurchaseOrder> order = root.join("order", JoinType.LEFT);
            Join<Payment, Milestone> terms = root.join("milestone", JoinType.LEFT);
            Predicate ownOrder = cb.equal(order.get("boughtBy"), side);
            where.add(side == Buyer.OWNER
                    ? cb.or(cb.isNull(order.get("id")), ownOrder)
                    : cb.or(ownOrder, cb.equal(terms.get("payee").get("id"), me)));
            if (text != null) {
                List<Predicate> any = new ArrayList<>(List.of(Specs.contains(cb, root.get("reference"), text),
                        Specs.contains(cb, root.get("note"), text)));
                Long id = Specs.asId(text);
                if (id != null) {
                    any.add(cb.equal(root.get("order").get("id"), id));
                }
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            if (modeCode != null) {
                where.add(cb.equal(root.get("mode"), modeCode));
            }
            if (kinds != null && !kinds.isEmpty()) {
                where.add(root.get("kind").in(kinds));
            }
            if (orderId != null) {
                where.add(cb.equal(root.get("order").get("id"), orderId));
            }
            if (milestoneId != null) {
                where.add(cb.equal(root.get("milestone").get("id"), milestoneId));
            }
            Specs.dateRange(cb, root.get("paidOn"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<Payment> page = payments.findAll(spec, params.pageable("paidOn", "id"));
        return PageResponse.of(page, page.getContent().stream().map(PaymentResponse::from).toList(), total(spec));
    }

    /** Sum of amount over every payment the filter matches (one query, not just one page). */
    private BigDecimal total(Specification<Payment> spec) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<BigDecimal> query = cb.createQuery(BigDecimal.class);
        Root<Payment> root = query.from(Payment.class);
        query.select(cb.sum(root.<BigDecimal>get("amount"))).where(spec.toPredicate(root, query, cb));
        BigDecimal sum = entityManager.createQuery(query).getSingleResult();
        return sum == null ? BigDecimal.ZERO : sum;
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
