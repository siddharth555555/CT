package com.ct.account;

import com.ct.account.dto.DealerAccountResponse;
import com.ct.account.dto.DealerOrderRow;
import com.ct.account.dto.DealerSummary;
import com.ct.account.dto.DealerTotals;
import com.ct.account.dto.LumpSumRequest;
import com.ct.account.dto.LumpSumResponse;
import com.ct.account.dto.SalesResponse;
import com.ct.account.dto.StatementLinkResponse;
import com.ct.account.dto.StatementResponse;
import com.ct.account.dto.SupplierTally;
import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.order.Buyer;
import com.ct.order.OrderLine;
import com.ct.order.OrderStatus;
import com.ct.order.PurchaseOrder;
import com.ct.order.PurchaseOrderRepository;
import com.ct.payment.MoneyAccess;
import com.ct.payment.Payment;
import com.ct.payment.PaymentAck;
import com.ct.payment.PaymentKind;
import com.ct.payment.PaymentRepository;
import com.ct.payment.PaymentService;
import com.ct.payment.PaymentState;
import com.ct.payment.dto.PaymentResponse;
import com.ct.project.ProjectMember;
import com.ct.project.ProjectMemberRepository;
import com.ct.project.ProjectRepository;
import com.ct.supplier.Supplier;
import com.ct.supplier.SupplierPageService;
import com.ct.supplier.SupplierRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Money with a dealer across sites. A buyer (owner or contractor) sees, per dealer, the orders their own
 * money side pays on every site, can pay several orders with one lump sum, and can share a read-only
 * statement link. A supplier sees what each site owes them and their sales. Only payments the dealer
 * confirmed count as paid.
 */
@Service
public class DealerAccountService {

    private static final Set<OrderStatus> DEAD = EnumSet.of(OrderStatus.REJECTED, OrderStatus.CANCELLED);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ProjectMemberRepository members;
    private final ProjectRepository projects;
    private final PurchaseOrderRepository orders;
    private final PaymentRepository payments;
    private final PaymentService paymentService;
    private final SupplierRepository suppliers;
    private final SupplierPageService supplierPages;
    private final StatementLinkRepository links;
    private final MoneyAccess money;
    private final ConfigService configService;
    private final AuditLog audit;

    public DealerAccountService(ProjectMemberRepository members, ProjectRepository projects,
                                PurchaseOrderRepository orders, PaymentRepository payments,
                                PaymentService paymentService, SupplierRepository suppliers,
                                SupplierPageService supplierPages, StatementLinkRepository links, MoneyAccess money,
                                ConfigService configService, AuditLog audit) {
        this.members = members;
        this.projects = projects;
        this.orders = orders;
        this.payments = payments;
        this.paymentService = paymentService;
        this.suppliers = suppliers;
        this.supplierPages = supplierPages;
        this.links = links;
        this.money = money;
        this.configService = configService;
        this.audit = audit;
    }

    /** Every dealer the caller's money side has orders with, biggest amount due first. */
    @Transactional(readOnly = true)
    public List<DealerSummary> dealers(Long userId) {
        Ledger ledger = ledger(mySides(userId), null);
        Map<Long, List<PurchaseOrder>> bySupplier = ledger.orders.stream()
                .collect(Collectors.groupingBy(o -> o.getSupplier().getId(), LinkedHashMap::new, Collectors.toList()));
        List<DealerSummary> out = new ArrayList<>();
        bySupplier.forEach((supplierId, list) -> {
            Supplier s = list.getFirst().getSupplier();
            DealerTotals totals = list.stream().map(ledger::totals).reduce(DealerTotals.ZERO, DealerTotals::plus);
            out.add(new DealerSummary(supplierId, s.displayName(), s.getPhone(), list.size(),
                    list.stream().map(o -> o.getProject().getName()).distinct().toList(), totals));
        });
        out.sort(Comparator.comparing((DealerSummary d) -> d.totals().due()).reversed());
        return out;
    }

    /** One dealer's orders on the caller's sites, oldest first. */
    @Transactional(readOnly = true)
    public DealerAccountResponse dealer(Long userId, Long supplierId) {
        Ledger ledger = ledger(mySides(userId), supplierId);
        if (ledger.orders.isEmpty()) {
            throw new ApiException(ErrorCode.SUPPLIER_NOT_FOUND);
        }
        Supplier s = ledger.orders.getFirst().getSupplier();
        List<DealerOrderRow> rows = ledger.orders.stream().map(ledger::row).toList();
        return new DealerAccountResponse(s.getId(), s.displayName(), s.getPhone(),
                rows.stream().map(DealerOrderRow::totals).reduce(DealerTotals.ZERO, DealerTotals::plus), rows);
    }

    /**
     * Pays a dealer one amount across the caller's open orders, oldest first: each order takes up to what
     * may still be paid on it. Every part is a normal payment (sharing a batch id) that waits for the dealer.
     *
     * @throws ApiException OVERPAYMENT if the amount is more than all those orders can take
     */
    @Transactional
    public LumpSumResponse lumpSum(Long userId, Long supplierId, LumpSumRequest request) {
        Map<Long, Buyer> sides = mySides(userId);
        if (request.projectId() != null) {
            Buyer side = sides.get(request.projectId());
            if (side == null) {
                throw new ApiException(ErrorCode.PROJECT_NOT_FOUND);
            }
            sides = Map.of(request.projectId(), side);
        }
        String mode = Codes.require(request.mode(), configService.paymentModes(), ErrorCode.INVALID_PAYMENT_MODE);
        Ledger ledger = ledger(sides, supplierId);
        String batch = UUID.randomUUID().toString();
        BigDecimal left = request.amount();
        LocalDate paidOn = request.paidOn() != null ? request.paidOn() : Dates.today();
        List<Payment> made = new ArrayList<>();
        for (PurchaseOrder order : ledger.orders) {
            BigDecimal room = ledger.payable(order);
            if (left.signum() <= 0 || room == null || room.signum() <= 0 || !order.isPayable()) {
                continue;
            }
            BigDecimal part = left.min(room);
            PaymentKind kind = !order.hasDeliveries() ? PaymentKind.ADVANCE
                    : part.compareTo(room) == 0 ? PaymentKind.FINAL : PaymentKind.PART;
            Payment payment = new Payment(order.getProject(), order, null, part, paidOn, mode, kind,
                    Text.trimToNull(request.reference()), Text.trimToNull(request.note()));
            payment.partOf(batch);
            made.add(paymentService.save(payment));
            left = left.subtract(part);
        }
        if (left.signum() > 0) {
            throw new ApiException(ErrorCode.OVERPAYMENT);
        }
        return new LumpSumResponse(batch, made.stream().map(p -> PaymentResponse.from(p, null)).toList());
    }

    /** Makes a statement link for this dealer covering the caller's sites; valid for config statement.link-days. */
    @Transactional
    public StatementLinkResponse shareStatement(Long userId, Long supplierId) {
        Map<Long, Buyer> sides = mySides(userId);
        Ledger ledger = ledger(sides, supplierId);
        if (ledger.orders.isEmpty()) {
            throw new ApiException(ErrorCode.SUPPLIER_NOT_FOUND);
        }
        Map<Long, Buyer> covered = new HashMap<>();
        ledger.orders.forEach(o -> covered.put(o.getProject().getId(), sides.get(o.getProject().getId())));
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expires = Instant.now().plus(Duration.ofDays(configService.statementLinkDays()));
        StatementLink link = links.saveAndFlush(new StatementLink(token, ledger.orders.getFirst().getSupplier(),
                expires, covered));
        covered.keySet().forEach(projectId -> audit.record(projectId, AuditTarget.STATEMENT, link.getId(),
                AuditAction.SHARED, "Statement link for " + link.getSupplier().displayName() + " until "
                        + expires.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()));
        return new StatementLinkResponse(token, "#/statement/" + token, expires);
    }

    /** The statement behind a link, as of now. No login; 404 once expired. */
    @Transactional(readOnly = true)
    public StatementResponse statement(String token) {
        StatementLink link = links.findByToken(token).filter(l -> !l.isExpired())
                .orElseThrow(() -> new ApiException(ErrorCode.STATEMENT_NOT_FOUND));
        Ledger ledger = ledger(link.getSides(), link.getSupplier().getId());
        List<DealerOrderRow> rows = ledger.orders.stream().map(ledger::row).toList();
        return new StatementResponse(link.getSupplier().displayName(), link.getCreatedAt(), link.getExpiresAt(),
                rows.stream().map(DealerOrderRow::totals).reduce(DealerTotals.ZERO, DealerTotals::plus), rows);
    }

    /** For the logged-in supplier: what each site owes them, and how many payments wait for their answer. */
    @Transactional(readOnly = true)
    public SupplierTally tally(Long userId) {
        Supplier me = supplierPages.mine(userId);
        Ledger ledger = supplierLedger(me);
        Map<Long, List<PurchaseOrder>> bySite = ledger.orders.stream()
                .collect(Collectors.groupingBy(o -> o.getProject().getId(), LinkedHashMap::new, Collectors.toList()));
        List<SupplierTally.Site> sites = new ArrayList<>();
        bySite.forEach((projectId, list) -> sites.add(new SupplierTally.Site(projectId,
                list.getFirst().getProject().getName(), list.size(),
                list.stream().map(ledger::totals).reduce(DealerTotals.ZERO, DealerTotals::plus))));
        int waiting = (int) ledger.payments.stream()
                .filter(p -> ledger.state(p) == PaymentState.PENDING).count();
        return new SupplierTally(sites.stream().map(SupplierTally.Site::totals)
                .reduce(DealerTotals.ZERO, DealerTotals::plus), sites, waiting);
    }

    /** For the logged-in supplier: payments on their orders, newest first; optionally one state only. */
    @Transactional(readOnly = true)
    public List<DealerOrderRow> supplierPayments(Long userId, PaymentState state) {
        Supplier me = supplierPages.mine(userId);
        Ledger ledger = supplierLedger(me);
        List<DealerOrderRow> rows = new ArrayList<>();
        for (PurchaseOrder order : ledger.orders.reversed()) {
            DealerOrderRow row = ledger.row(order);
            List<PaymentResponse> picked = row.payments().stream()
                    .filter(p -> state == null || p.state() == state).toList();
            if (!picked.isEmpty()) {
                rows.add(new DealerOrderRow(row.projectId(), row.projectName(), row.orderId(), row.placedAt(),
                        row.expectedOn(), row.status(), row.opening(), row.items(), row.totals(), row.payable(),
                        picked));
            }
        }
        return rows;
    }

    /**
     * The supplier's CT sales, grouped by category, item, site or month, within an optional date range
     * on when the order was placed. Opening balances and turned-down or cancelled orders don't count.
     */
    @Transactional(readOnly = true)
    public SalesResponse sales(Long userId, String groupBy, LocalDate from, LocalDate to) {
        Supplier me = supplierPages.mine(userId);
        ZoneId india = ZoneId.of("Asia/Kolkata");
        Map<String, String> labels = configService.supplyItemLabels();
        List<PurchaseOrder> list = orders.findBySupplierIdAndStatusNotInOrderByIdAsc(me.getId(), DEAD).stream()
                .filter(o -> !o.isOpeningBalance())
                .toList();
        Map<String, Object[]> rows = new TreeMap<>();
        BigDecimal total = BigDecimal.ZERO;
        LocalDate today = Dates.today();
        Set<String> lately = new java.util.HashSet<>();
        Set<String> before = new java.util.HashSet<>();
        for (PurchaseOrder o : list) {
            LocalDate placed = o.getCreatedAt().atZone(india).toLocalDate();
            for (OrderLine l : o.getLines()) {
                if (!placed.isBefore(today.minusDays(30))) {
                    lately.add(l.getItem());
                } else if (!placed.isBefore(today.minusDays(120))) {
                    before.add(l.getItem());
                }
            }
            if ((from != null && placed.isBefore(from)) || (to != null && placed.isAfter(to))) {
                continue;
            }
            for (OrderLine l : o.getLines()) {
                String key;
                String label;
                switch (groupBy) {
                    case "item" -> {
                        key = l.getItemName() != null ? l.getItemName() : labels.getOrDefault(l.getItem(), l.getItem());
                        label = key + " (" + l.getUnit() + ")";
                    }
                    case "site" -> {
                        key = String.valueOf(o.getProject().getId());
                        label = o.getProject().getName();
                    }
                    case "month" -> {
                        key = placed.toString().substring(0, 7);
                        label = key;
                    }
                    default -> {
                        key = l.getItem();
                        label = labels.getOrDefault(l.getItem(), l.getItem());
                    }
                }
                Object[] r = rows.computeIfAbsent(key, k -> new Object[]{label, new java.util.HashSet<Long>(),
                        BigDecimal.ZERO, BigDecimal.ZERO});
                @SuppressWarnings("unchecked")
                Set<Long> ids = (Set<Long>) r[1];
                ids.add(o.getId());
                BigDecimal amount = l.amount() == null ? BigDecimal.ZERO : l.amount();
                r[2] = ((BigDecimal) r[2]).add(amount);
                r[3] = ((BigDecimal) r[3]).add(l.deliveredAmount() == null ? BigDecimal.ZERO : l.deliveredAmount());
                total = total.add(amount);
            }
        }
        List<SalesResponse.Row> out = rows.entrySet().stream()
                .map(e -> new SalesResponse.Row(e.getKey(), (String) e.getValue()[0],
                        ((Set<?>) e.getValue()[1]).size(), (BigDecimal) e.getValue()[2], (BigDecimal) e.getValue()[3]))
                .sorted(Comparator.comparing(SalesResponse.Row::ordered).reversed())
                .toList();
        List<String> quiet = before.stream().filter(c -> !lately.contains(c)).sorted()
                .map(c -> labels.getOrDefault(c, c)).toList();
        return new SalesResponse(groupBy, out, total, quiet);
    }

    /** Project id -> the caller's money side there, for every site where they handle money. */
    private Map<Long, Buyer> mySides(Long userId) {
        Map<Long, Buyer> sides = new HashMap<>();
        for (ProjectMember m : members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId)) {
            Buyer side = money.side(m.getProject().getId());
            if (side != null) {
                sides.put(m.getProject().getId(), side);
            }
        }
        return sides;
    }

    /** Orders bought by the given side on each site (optionally one dealer), with their payments. */
    private Ledger ledger(Map<Long, Buyer> sides, Long supplierId) {
        if (sides.isEmpty()) {
            return new Ledger(List.of(), List.of(), Map.of());
        }
        List<PurchaseOrder> list = orders.findByProjectIdInAndStatusNotInOrderByIdAsc(sides.keySet(), DEAD).stream()
                .filter(o -> o.getBoughtBy() == sides.get(o.getProject().getId()))
                .filter(o -> supplierId == null || o.getSupplier().getId().equals(supplierId))
                .toList();
        return withPayments(list);
    }

    private Ledger supplierLedger(Supplier me) {
        return withPayments(orders.findBySupplierIdAndStatusNotInOrderByIdAsc(me.getId(), DEAD));
    }

    private Ledger withPayments(List<PurchaseOrder> list) {
        List<Payment> paid = list.isEmpty() ? List.of()
                : payments.findByOrderIdInOrderByPaidOnAscIdAsc(list.stream().map(PurchaseOrder::getId).toList());
        return new Ledger(list, paid, paymentService.acksFor(paid));
    }

    /** Orders with their payments and the dealer's answers, worked out once. */
    private static final class Ledger {
        final List<PurchaseOrder> orders;
        final List<Payment> payments;
        final Map<Long, PaymentAck> acks;
        final Map<Long, List<Payment>> byOrder;

        Ledger(List<PurchaseOrder> orders, List<Payment> payments, Map<Long, PaymentAck> acks) {
            this.orders = orders;
            this.payments = payments;
            this.acks = acks;
            this.byOrder = payments.stream().collect(Collectors.groupingBy(p -> p.getOrder().getId()));
        }

        PaymentState state(Payment p) {
            return PaymentResponse.state(p, acks.get(p.getId()));
        }

        DealerTotals totals(PurchaseOrder o) {
            BigDecimal paid = BigDecimal.ZERO;
            BigDecimal pending = BigDecimal.ZERO;
            BigDecimal disputed = BigDecimal.ZERO;
            for (Payment p : byOrder.getOrDefault(o.getId(), List.of())) {
                switch (state(p)) {
                    case CONFIRMED -> paid = paid.add(p.getAmount());
                    case NOT_RECEIVED -> {
                        pending = pending.add(p.getAmount());
                        disputed = disputed.add(p.getAmount());
                    }
                    default -> pending = pending.add(p.getAmount());
                }
            }
            BigDecimal ordered = o.getLines().stream().map(OrderLine::amount).filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal delivered = o.deliveredValue();
            return new DealerTotals(ordered, delivered, paid, pending, disputed, delivered.subtract(paid));
        }

        BigDecimal payable(PurchaseOrder o) {
            BigDecimal total = o.total();
            if (total == null) {
                return null;
            }
            DealerTotals t = totals(o);
            return total.subtract(t.paid()).subtract(t.pending());
        }

        DealerOrderRow row(PurchaseOrder o) {
            String items = o.getLines().stream()
                    .map(l -> (l.getItemName() != null ? l.getItemName() : l.getItem()) + " "
                            + l.getQuantity().stripTrailingZeros().toPlainString() + " " + l.getUnit())
                    .collect(Collectors.joining(", "));
            return new DealerOrderRow(o.getProject().getId(), o.getProject().getName(), o.getId(), o.getCreatedAt(),
                    o.getExpectedOn(), o.getStatus(), o.isOpeningBalance(), o.isOpeningBalance() ? "Opening balance"
                    : items, totals(o), payable(o), byOrder.getOrDefault(o.getId(), List.of()).stream()
                    .map(p -> PaymentResponse.from(p, acks.get(p.getId()))).toList());
        }
    }
}
