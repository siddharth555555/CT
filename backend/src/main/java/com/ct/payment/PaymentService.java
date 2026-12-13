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
import com.ct.notify.NotificationService;
import com.ct.notify.NotificationType;
import com.ct.order.OrderService;
import com.ct.payment.dto.PaymentResponse;
import com.ct.payment.dto.ReceiptRequest;
import com.ct.payment.dto.ReceiptResponse;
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
import org.springframework.transaction.annotation.Propagation;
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
    private final PaymentAckRepository acks;
    private final SupplierReceiptRepository receipts;
    private final NotificationService notifications;

    public PaymentService(PaymentRepository payments, ProjectRepository projects, PurchaseOrderRepository orders,
                          MilestoneRepository milestones, ConfigService configService, EntityManager entityManager,
                          AuditLog audit, MoneyAccess money, PaymentAckRepository acks,
                          SupplierReceiptRepository receipts, NotificationService notifications) {
        this.acks = acks;
        this.receipts = receipts;
        this.notifications = notifications;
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
        if (summary.payable() != null && request.amount().compareTo(summary.payable()) > 0) {
            throw new ApiException(ErrorCode.OVERPAYMENT);
        }

        LocalDate paidOn = request.paidOn() != null ? request.paidOn() : Dates.today();
        Payment payment = save(new Payment(project, order, milestone, request.amount(), paidOn,
                mode, request.kind(), Text.trimToNull(request.reference()), Text.trimToNull(request.note())));
        return PaymentResponse.from(payment, null);
    }

    /**
     * Saves a checked payment, audits it and, for an order, asks its supplier to confirm it. Also used by
     * lump sums, which split one amount into per-order payments.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Payment save(Payment payment) {
        payments.save(payment);
        PurchaseOrder order = payment.getOrder();
        Long projectId = payment.getProject().getId();
        audit.record(projectId, AuditTarget.PAYMENT, payment.getId(), AuditAction.RECORDED,
                plain(payment.getAmount()) + " " + payment.getMode() + " " + payment.getKind()
                        + (order != null ? " for order " + order.getId() : " for milestone "
                        + payment.getMilestone().getId())
                        + (payment.getReference() != null ? ", ref " + payment.getReference() : "")
                        + (payment.getBatchId() != null ? ", part of a lump sum" : ""));
        payments.flush();
        if (order != null && order.getSupplier().getUser() == null) {
            // A contact-only supplier has no account to accept with; the buyer side speaks for them,
            // as it does for their orders.
            acks.save(new PaymentAck(payment, AckStatus.CONFIRMED, "Supplier has no account"));
        } else if (order != null) {
            notifications.notify(order.getSupplier().getUser().getId(), NotificationType.PAYMENT_RECORDED,
                    payment.getProject().getName() + " paid ₹" + plain(payment.getAmount()) + " on order "
                            + order.getId() + ". Did you get it?", OrderService.link(order));
        }
        return payment;
    }

    /**
     * The order's own supplier answers a payment: got it (CONFIRMED) or not received. A not-received
     * payment may later be confirmed; a confirmed one can't change. The payer is told.
     *
     * @throws ApiException PAYMENT_NOT_FOUND if it isn't a payment on the caller's own order;
     *                      INVALID_PAYMENT_STATE if already confirmed
     */
    @Transactional
    public PaymentResponse answer(Long projectId, Long paymentId, AckStatus status, String note) {
        Payment payment = payments.findById(paymentId)
                .filter(p -> p.getProject().getId().equals(projectId) && p.getOrder() != null)
                .filter(p -> MoneyAccess.isOwnSupplier(p.getOrder()))
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_NOT_FOUND));
        String text = Text.trimToNull(note);
        PaymentAck ack = acks.findByPaymentId(paymentId).orElse(null);
        if (ack != null && ack.getStatus() == AckStatus.CONFIRMED) {
            throw new ApiException(ErrorCode.INVALID_PAYMENT_STATE);
        }
        if (ack == null) {
            ack = acks.save(new PaymentAck(payment, status, text));
        } else {
            ack.change(status, text);
        }
        acks.flush();
        PurchaseOrder order = payment.getOrder();
        audit.record(projectId, AuditTarget.PAYMENT, paymentId,
                status == AckStatus.CONFIRMED ? AuditAction.CONFIRMED : AuditAction.DISPUTED,
                order.getSupplier().displayName() + (status == AckStatus.CONFIRMED ? " got " : " did not get ")
                        + plain(payment.getAmount()) + " for order " + order.getId() + (text != null ? ": " + text : ""));
        notifications.notify(payment.getCreatedBy(), status == AckStatus.CONFIRMED
                        ? NotificationType.PAYMENT_CONFIRMED : NotificationType.PAYMENT_NOT_RECEIVED,
                order.getSupplier().displayName() + (status == AckStatus.CONFIRMED ? " confirmed ₹" : " says they didn't get ₹")
                        + plain(payment.getAmount()) + " on order " + order.getId(), OrderService.link(order));
        return PaymentResponse.from(payment, ack);
    }

    /**
     * The order's supplier records money they got that the site hasn't entered. It waits for the paying
     * side, who is told.
     */
    @Transactional
    public ReceiptResponse addReceipt(Long projectId, Long orderId, ReceiptRequest request) {
        PurchaseOrder order = orders.getOrThrow(orderId, projectId);
        if (!MoneyAccess.isOwnSupplier(order)) {
            throw new ApiException(ErrorCode.ORDER_NOT_FOUND);
        }
        if (!order.isPayable()) {
            throw new ApiException(ErrorCode.INVALID_ORDER_STATE);
        }
        String mode = Codes.require(request.mode(), configService.paymentModes(), ErrorCode.INVALID_PAYMENT_MODE);
        SupplierReceipt receipt = receipts.saveAndFlush(new SupplierReceipt(order, request.amount(),
                request.receivedOn() != null ? request.receivedOn() : Dates.today(), mode,
                Text.trimToNull(request.reference()), Text.trimToNull(request.note())));
        audit.record(projectId, AuditTarget.RECEIPT, receipt.getId(), AuditAction.RECORDED,
                order.getSupplier().displayName() + " says they got " + plain(request.amount()) + " " + mode
                        + " for order " + orderId);
        notifications.notify(order.getCreatedBy(), NotificationType.RECEIPT_RECORDED,
                order.getSupplier().displayName() + " says they got ₹" + plain(request.amount()) + " on order "
                        + orderId + ". Please confirm.", OrderService.link(order));
        return ReceiptResponse.from(receipt);
    }

    /**
     * Receipts on the project: the paying side sees those on its own orders, a supplier only theirs.
     *
     * @param status optional filter
     */
    @Transactional(readOnly = true)
    public List<ReceiptResponse> receipts(Long projectId, ReceiptStatus status, Long orderId) {
        Buyer side = money.side(projectId);
        return receipts.findByProjectIdOrderByIdDesc(projectId).stream()
                .filter(r -> MoneyAccess.isOwnSupplier(r.getOrder()) || side == r.getOrder().getBoughtBy())
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> orderId == null || r.getOrder().getId().equals(orderId))
                .map(ReceiptResponse::from)
                .toList();
    }

    /**
     * The paying side answers a receipt: yes creates a confirmed payment for it (checked against the
     * balance like any payment); no sends it back with a note. The supplier is told.
     */
    @Transactional
    public ReceiptResponse decideReceipt(Long projectId, Long receiptId, boolean accept, String note) {
        SupplierReceipt receipt = receipts.findByIdAndProjectId(receiptId, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.RECEIPT_NOT_FOUND));
        PurchaseOrder order = receipt.getOrder();
        if (!money.pays(projectId, order)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        if (receipt.getStatus() != ReceiptStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_RECEIPT_STATE);
        }
        String text = Text.trimToNull(note);
        if (accept) {
            PaymentSummary summary = forOrder(order);
            if (summary.payable() != null && receipt.getAmount().compareTo(summary.payable()) > 0) {
                throw new ApiException(ErrorCode.OVERPAYMENT);
            }
            Payment payment = payments.save(new Payment(receipt.getProject(), order, null, receipt.getAmount(),
                    receipt.getReceivedOn(), receipt.getMode(), order.hasDeliveries() ? PaymentKind.PART
                    : PaymentKind.ADVANCE, receipt.getReference(), "Entered by the supplier"
                    + (receipt.getNote() != null ? ": " + receipt.getNote() : "")));
            acks.save(new PaymentAck(payment, AckStatus.CONFIRMED, "Entered by the supplier"));
            receipt.confirm(payment);
            audit.record(projectId, AuditTarget.PAYMENT, payment.getId(), AuditAction.RECORDED,
                    plain(payment.getAmount()) + " " + payment.getMode() + " for order " + order.getId()
                            + ", from the supplier's entry");
        } else {
            receipt.reject(text);
        }
        receipts.flush();
        audit.record(projectId, AuditTarget.RECEIPT, receiptId, accept ? AuditAction.CONFIRMED : AuditAction.REJECTED,
                plain(receipt.getAmount()) + " for order " + order.getId() + (text != null ? ": " + text : ""));
        notifications.notify(order.getSupplier().getUser() == null ? null : order.getSupplier().getUser().getId(),
                NotificationType.RECEIPT_DECIDED, order.getProject().getName()
                        + (accept ? " confirmed ₹" : " did not agree to ₹") + plain(receipt.getAmount())
                        + " on order " + order.getId() + (!accept && text != null ? ": " + text : ""),
                OrderService.link(order));
        return ReceiptResponse.from(receipt);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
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
        Map<Long, PaymentAck> answers = acksFor(page.getContent());
        return PageResponse.of(page, page.getContent().stream()
                .map(p -> PaymentResponse.from(p, answers.get(p.getId()))).toList(), total(spec));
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
        List<Payment> list = payments.findByOrderIdOrderByPaidOnAscIdAsc(orderId);
        Map<Long, PaymentAck> answers = acksFor(list);
        return list.stream().map(p -> PaymentResponse.from(p, answers.get(p.getId()))).toList();
    }

    /** The order's money; only payments its supplier confirmed count as paid. */
    public PaymentSummary forOrder(PurchaseOrder order) {
        List<Payment> list = payments.findByOrderIdOrderByPaidOnAscIdAsc(order.getId());
        Map<Long, PaymentAck> answers = acksFor(list);
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        for (Payment p : list) {
            if (PaymentResponse.state(p, answers.get(p.getId())) == PaymentState.CONFIRMED) {
                paid = paid.add(p.getAmount());
            } else {
                pending = pending.add(p.getAmount());
            }
        }
        return forOrder(order, paid, pending);
    }

    public PaymentSummary forOrder(PurchaseOrder order, BigDecimal paid, BigDecimal pending) {
        return PaymentSummary.of(order.total(), paid, pending, order.hasDeliveries());
    }

    /** Answers on these payments, by payment id. */
    public Map<Long, PaymentAck> acksFor(List<Payment> list) {
        List<Long> ids = list.stream().filter(p -> p.getOrder() != null).map(Payment::getId).toList();
        Map<Long, PaymentAck> out = new HashMap<>();
        if (!ids.isEmpty()) {
            acks.findByPaymentIds(ids).forEach(a -> out.put(a.getPayment().getId(), a));
        }
        return out;
    }

    public PaymentSummary forMilestone(Milestone milestone, BigDecimal paid) {
        return PaymentSummary.of(milestone.getAmount(), paid, milestone.getStatus() == MilestoneStatus.APPROVED);
    }

    public PaymentSummary forMilestone(Milestone milestone) {
        return forMilestone(milestone, sum(payments.findByMilestoneIdOrderByPaidOnAscIdAsc(milestone.getId())));
    }

    /** Confirmed total paid per order id, for every order of the project. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> paidByOrder(Long projectId) {
        return byOrder(projectId, true);
    }

    /** Recorded but not yet confirmed per order id, for every order of the project. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> pendingByOrder(Long projectId) {
        return byOrder(projectId, false);
    }

    private Map<Long, BigDecimal> byOrder(Long projectId, boolean confirmed) {
        List<Payment> list = payments.findByProjectIdOrderByPaidOnDescIdDesc(projectId);
        Map<Long, PaymentAck> answers = acksFor(list);
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (Payment p : list) {
            if (p.getOrder() != null
                    && (PaymentResponse.state(p, answers.get(p.getId())) == PaymentState.CONFIRMED) == confirmed) {
                totals.merge(p.getOrder().getId(), p.getAmount(), BigDecimal::add);
            }
        }
        return totals;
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
