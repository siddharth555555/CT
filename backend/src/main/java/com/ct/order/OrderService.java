package com.ct.order;

import com.ct.attachment.AttachmentRepository;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.dailylog.DailyLogService;
import com.ct.dailylog.UsedItem;
import com.ct.order.dto.BillRequest;
import com.ct.order.dto.CreateOrderRequest;
import com.ct.order.dto.DeliveryRequest;
import com.ct.order.dto.OrderLineRequest;
import com.ct.order.dto.OrderResponse;
import com.ct.order.dto.StockResponse;
import com.ct.payment.PaymentService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.supplier.ProjectSupplier;
import com.ct.supplier.ProjectSupplierRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Orders to suppliers (roadmap F14, F16, F22). Members see all of a project's orders; a supplier sees
 * and acts on only their own. Money (total / paid / balance) is shown to those with VIEW_PAYMENTS
 * and to the order's own supplier.
 */
@Service
public class OrderService {

    /** Orders that don't count towards stock. */
    private static final Set<OrderStatus> DEAD = EnumSet.of(OrderStatus.REJECTED, OrderStatus.CANCELLED);

    private final PurchaseOrderRepository orders;
    private final ProjectRepository projects;
    private final ProjectSupplierRepository projectSuppliers;
    private final ConfigService configService;
    private final ProjectAccess access;
    private final PaymentService paymentService;
    private final AttachmentRepository attachments;
    private final DailyLogService dailyLogService;

    public OrderService(PurchaseOrderRepository orders, ProjectRepository projects,
                        ProjectSupplierRepository projectSuppliers, ConfigService configService,
                        ProjectAccess access, PaymentService paymentService, AttachmentRepository attachments,
                        DailyLogService dailyLogService) {
        this.orders = orders;
        this.projects = projects;
        this.projectSuppliers = projectSuppliers;
        this.configService = configService;
        this.access = access;
        this.paymentService = paymentService;
        this.attachments = attachments;
        this.dailyLogService = dailyLogService;
    }

    /**
     * Places an order with a supplier linked to the project. Items and units must be in config; the
     * ordered items are also merged into the supplier's item list for this project.
     */
    @Transactional
    public OrderResponse place(Long projectId, CreateOrderRequest request) {
        Project project = projects.getOrThrow(projectId);
        ProjectSupplier link = projectSuppliers.findByProjectIdAndSupplierId(projectId, request.supplierId())
                .filter(ProjectSupplier::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));

        Set<String> allowedItems = configService.supplyItems();
        Set<String> allowedUnits = configService.supplyUnits();
        PurchaseOrder order = new PurchaseOrder(project, link.getSupplier(), Text.trimToNull(request.notes()));
        List<String> items = new ArrayList<>();
        for (OrderLineRequest line : request.lines()) {
            String item = Codes.require(line.item(), allowedItems, ErrorCode.INVALID_SUPPLY_ITEM);
            String unit = Codes.require(line.unit(), allowedUnits, ErrorCode.INVALID_UNIT);
            order.addLine(item, unit, line.quantity(), line.rate());
            items.add(item);
        }
        link.mergeItems(items);
        orders.saveAndFlush(order);
        return detail(projectId, order);
    }

    /**
     * Filtered page, newest first by default. A supplier gets only their own orders. Search matches the
     * order number, supplier name and line items; the date range is on when the order was placed;
     * {@code unchecked} keeps orders with a delivery the site hasn't checked yet.
     */
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> list(Long projectId, ListParams params, List<OrderStatus> statuses,
                                            Long supplierId, boolean unchecked) {
        String text = params.text();
        Long ownUser = isSupplier(projectId) ? CurrentUser.id() : null;
        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("project").get("id"), projectId));
            if (ownUser != null) {
                where.add(cb.equal(root.get("supplier").get("user").get("id"), ownUser));
            }
            if (text != null) {
                Subquery<Long> item = query.subquery(Long.class);
                Root<OrderLine> line = item.from(OrderLine.class);
                item.select(line.get("id")).where(cb.equal(line.get("order"), root),
                        Specs.contains(cb, line.get("item"), text));
                List<Predicate> any = new ArrayList<>(List.of(
                        Specs.contains(cb, root.get("supplier").get("name"), text), cb.exists(item)));
                Long id = Specs.asId(text);
                if (id != null) {
                    any.add(cb.equal(root.get("id"), id));
                }
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            if (statuses != null && !statuses.isEmpty()) {
                where.add(root.get("status").in(statuses));
            }
            if (supplierId != null) {
                where.add(cb.equal(root.get("supplier").get("id"), supplierId));
            }
            if (unchecked) {
                Subquery<Long> recorded = query.subquery(Long.class);
                Root<OrderLine> line = recorded.from(OrderLine.class);
                recorded.select(line.get("id")).where(cb.equal(line.get("order"), root),
                        cb.equal(line.get("deliveryStatus"), DeliveryStatus.RECORDED));
                where.add(cb.exists(recorded));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<PurchaseOrder> page = orders.findAll(spec, params.pageable("createdAt", "id"));

        Map<Long, PurchaseOrder> loaded = new HashMap<>();
        orders.findByIdIn(page.getContent().stream().map(PurchaseOrder::getId).toList())
                .forEach(o -> loaded.put(o.getId(), o));
        boolean seesAllMoney = access.has(projectId, Permission.VIEW_PAYMENTS);
        Map<Long, BigDecimal> paid = paymentService.paidByOrder(projectId);
        var files = attachments.forOrderLines(loaded.values().stream()
                .flatMap(o -> o.getLines().stream()).map(OrderLine::getId).toList());
        List<OrderResponse> items = page.getContent().stream()
                .map(o -> loaded.get(o.getId()))
                .map(o -> OrderResponse.from(o, seesAllMoney || isOwn(o)
                        ? paymentService.forOrder(o, paid.getOrDefault(o.getId(), BigDecimal.ZERO)) : null, null, files))
                .toList();
        return PageResponse.of(page, items, null);
    }

    /** One order with its lines, and its payments if the caller may see them. */
    @Transactional(readOnly = true)
    public OrderResponse get(Long projectId, Long orderId) {
        return detail(projectId, visibleOrder(projectId, orderId));
    }

    @Transactional
    public OrderResponse accept(Long projectId, Long orderId) {
        return change(projectId, orderId, PurchaseOrder::accept);
    }

    @Transactional
    public OrderResponse reject(Long projectId, Long orderId) {
        return change(projectId, orderId, PurchaseOrder::reject);
    }

    @Transactional
    public OrderResponse cancel(Long projectId, Long orderId) {
        return change(projectId, orderId, PurchaseOrder::cancel);
    }

    /** Adds a delivery to a line (date defaults to today), with the bill if it came along. */
    @Transactional
    public OrderResponse recordDelivery(Long projectId, Long orderId, Long lineId, DeliveryRequest request) {
        return change(projectId, orderId, order -> {
            order.recordDelivery(lineId, request.quantity(),
                    request.deliveredOn() != null ? request.deliveredOn() : Dates.today());
            String billNo = Text.trimToNull(request.billNo());
            if (billNo != null) {
                order.setBill(lineId, billNo, request.billDate());
            }
        });
    }

    @Transactional
    public OrderResponse setBill(Long projectId, Long orderId, Long lineId, BillRequest request) {
        return change(projectId, orderId, order -> order.setBill(lineId, request.billNo().trim(), request.billDate()));
    }

    /** Site confirms (true) or disputes (false) a line's recorded delivery. */
    @Transactional
    public OrderResponse checkDelivery(Long projectId, Long orderId, Long lineId, boolean ok) {
        return change(projectId, orderId, order -> order.checkDelivery(lineId, ok, CurrentUser.id()));
    }

    /**
     * Ordered, delivered, confirmed and used quantity per item and unit, over all orders that aren't
     * rejected or cancelled plus the daily log. An item used but never ordered still shows, with
     * negative stock, so the mismatch is visible.
     */
    @Transactional(readOnly = true)
    public List<StockResponse> stock(Long projectId) {
        Map<String, BigDecimal[]> totals = new TreeMap<>();
        for (PurchaseOrder order : liveOrders(projectId)) {
            for (OrderLine line : order.getLines()) {
                BigDecimal[] t = totals.computeIfAbsent(line.getItem() + "|" + line.getUnit(), k -> zeros());
                t[0] = t[0].add(line.getQuantity());
                t[1] = t[1].add(line.getDeliveredQty());
                if (line.getDeliveryStatus() == DeliveryStatus.CONFIRMED) {
                    t[2] = t[2].add(line.getDeliveredQty());
                }
            }
        }
        for (UsedItem used : dailyLogService.usedTotals(projectId).values()) {
            BigDecimal[] t = totals.computeIfAbsent(used.key(), k -> zeros());
            t[3] = t[3].add(used.quantity());
        }
        return totals.entrySet().stream().map(e -> {
            String[] key = e.getKey().split("\\|");
            BigDecimal[] t = e.getValue();
            return new StockResponse(key[0], key[1], t[0], t[1], t[2], t[3], t[1].subtract(t[3]));
        }).toList();
    }

    /** The project's orders that count (not rejected or cancelled), with supplier and lines. */
    @Transactional(readOnly = true)
    public List<PurchaseOrder> liveOrders(Long projectId) {
        return orders.findByProjectIdAndStatusNotIn(projectId, DEAD);
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private OrderResponse change(Long projectId, Long orderId, Consumer<PurchaseOrder> action) {
        PurchaseOrder order = visibleOrder(projectId, orderId);
        action.accept(order);
        orders.flush();
        return detail(projectId, order);
    }

    private OrderResponse detail(Long projectId, PurchaseOrder order) {
        boolean seesMoney = access.has(projectId, Permission.VIEW_PAYMENTS) || isOwn(order);
        var files = attachments.forOrderLines(order.getLines().stream().map(OrderLine::getId).toList());
        return seesMoney
                ? OrderResponse.from(order, paymentService.forOrder(order),
                        paymentService.listForOrder(order.getId()), files)
                : OrderResponse.from(order, null, null, files);
    }

    /**
     * The order, if the caller may see it: members see all, a supplier only their own (else 404).
     * Also used by attachments, so a supplier can't reach another supplier's photos or bills.
     */
    @Transactional(readOnly = true)
    public PurchaseOrder visibleOrder(Long projectId, Long orderId) {
        return requireVisible(projectId, orders.getOrThrow(orderId, projectId));
    }

    /** The order holding a line, with the same visibility rule as {@link #visibleOrder}. */
    @Transactional(readOnly = true)
    public PurchaseOrder visibleOrderOfLine(Long projectId, Long lineId) {
        return requireVisible(projectId, orders.findByLines_IdAndProjectId(lineId, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.ORDER_LINE_NOT_FOUND)));
    }

    private PurchaseOrder requireVisible(Long projectId, PurchaseOrder order) {
        if (isSupplier(projectId) && !isOwn(order)) {
            throw new ApiException(ErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    private boolean isSupplier(Long projectId) {
        return access.roleOf(projectId) == Role.SUPPLIER;
    }

    private static boolean isOwn(PurchaseOrder order) {
        return order.getSupplier().getUser() != null
                && order.getSupplier().getUser().getId().equals(CurrentUser.id());
    }
}
