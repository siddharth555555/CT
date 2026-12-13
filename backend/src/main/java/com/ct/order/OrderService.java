package com.ct.order;

import com.ct.attachment.AttachmentRepository;
import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.Changes;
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
import com.ct.order.dto.TruckArrivedRequest;
import com.ct.payment.MoneyAccess;
import com.ct.payment.PaymentService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import com.ct.notify.NotificationService;
import com.ct.notify.NotificationType;
import com.ct.supplier.ProjectSupplier;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import com.ct.supplier.ProjectSupplierRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Orders to suppliers (roadmap F14, F16, F22): placed by the site, delivered one truck at a time, checked
 * truck by truck, billed per line. A truck can also be logged as it arrives, with no order before
 * ({@link #truckArrived}). Every change goes into the project's history (F05). Members see all of a
 * project's orders; a supplier sees and acts on only their own. Whose money an order is, and so who sees
 * its money and rates, is decided by {@link MoneyAccess}.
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
    private final AuditLog audit;
    private final MoneyAccess money;
    private final NotificationService notifications;
    private final AppUserRepository users;

    public OrderService(PurchaseOrderRepository orders, ProjectRepository projects,
                        ProjectSupplierRepository projectSuppliers, ConfigService configService,
                        ProjectAccess access, PaymentService paymentService, AttachmentRepository attachments,
                        DailyLogService dailyLogService, AuditLog audit, MoneyAccess money,
                        NotificationService notifications, AppUserRepository users) {
        this.notifications = notifications;
        this.users = users;
        this.audit = audit;
        this.money = money;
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
     * ordered items are also merged into the supplier's item list for this project. Who buys it follows
     * {@link MoneyAccess#buyerOfNewOrder}.
     */
    @Transactional
    public OrderResponse place(Long projectId, CreateOrderRequest request) {
        PurchaseOrder order = newOrder(projectId, request.supplierId(), request.notes(), request.lines());
        Integer leadDays = order.getSupplier().getLeadTimeDays();
        order.expectOn(request.expectedOn() != null ? request.expectedOn()
                : leadDays != null ? Dates.today().plusDays(leadDays) : null);
        audit.record(projectId, AuditTarget.ORDER, order.getId(), AuditAction.PLACED, describe(order)
                + (order.getExpectedOn() != null ? ", wanted by " + order.getExpectedOn() : ""));
        notifications.notify(supplierUser(order), NotificationType.ORDER_PLACED,
                "New order from " + order.getProject().getName() + ": " + summary(order), link(order));
        return detail(projectId, order);
    }

    /**
     * Brings in what a firm already owes a dealer from before CT: a delivered one-line order for the
     * amount, so balances, lump sums and statements include it. It never counts for stock or alerts.
     */
    @Transactional
    public OrderResponse openingBalance(Long projectId, Long supplierId, BigDecimal amount, String note) {
        PurchaseOrder order = newOrder(projectId, supplierId, note == null ? "Opening balance" : note,
                List.of(new OrderLineRequest("OTHER", "NOS", BigDecimal.ONE, amount, "Opening balance")));
        order.markOpeningBalance();
        orders.flush();
        audit.record(projectId, AuditTarget.ORDER, order.getId(), AuditAction.PLACED,
                "Opening balance " + plain(amount) + " for " + order.getSupplier().displayName());
        return detail(projectId, order);
    }

    /**
     * Logs a truck as it arrives, with no order placed before: a one-line order for what came, accepted
     * at once, with the truck on it (and its bill if given). A supplier may log only their own truck.
     *
     * @throws ApiException PROJECT_COMPLETED; SUPPLIER_NOT_FOUND if the supplier isn't linked (or isn't the
     *                      calling supplier); INVALID_LOCATION if only one of latitude and longitude is given
     */
    @Transactional
    public OrderResponse truckArrived(Long projectId, TruckArrivedRequest request) {
        DeliveryRequest truck = request.delivery();
        PurchaseOrder order = newOrder(projectId, request.supplierId(), "Logged as the truck arrived",
                List.of(new OrderLineRequest(request.item(), request.unit(), truck.quantity(), request.rate())));
        if (isSupplier(projectId) && !isOwn(order)) {
            throw new ApiException(ErrorCode.SUPPLIER_NOT_FOUND);
        }
        order.accept();
        audit.record(projectId, AuditTarget.ORDER, order.getId(), AuditAction.PLACED,
                describe(order) + ", logged as the truck arrived");
        return recordDelivery(projectId, order.getId(), order.getLines().getFirst().getId(), truck);
    }

    /** Builds and saves an order to a linked supplier, merging its items into the supplier's list. */
    private PurchaseOrder newOrder(Long projectId, Long supplierId, String notes, List<OrderLineRequest> lines) {
        Project project = projects.getOrThrow(projectId);
        project.requireNotCompleted();
        ProjectSupplier link = projectSuppliers.findByProjectIdAndSupplierId(projectId, supplierId)
                .filter(ProjectSupplier::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.SUPPLIER_NOT_FOUND));

        Set<String> allowedItems = configService.supplyItems();
        Set<String> allowedUnits = configService.supplyUnits();
        PurchaseOrder order = new PurchaseOrder(project, link.getSupplier(), money.buyerOfNewOrder(project),
                Text.trimToNull(notes));
        List<String> items = new ArrayList<>();
        for (OrderLineRequest line : lines) {
            String item = Codes.require(line.item(), allowedItems, ErrorCode.INVALID_SUPPLY_ITEM);
            String unit = Codes.require(line.unit(), allowedUnits, ErrorCode.INVALID_UNIT);
            order.addLine(item, Text.trimToNull(line.itemName()), unit, line.quantity(), line.rate());
            items.add(item);
        }
        link.mergeItems(items);
        return orders.saveAndFlush(order);
    }

    private static String describe(PurchaseOrder order) {
        return order.getSupplier().getName() + ": " + order.getLines().stream()
                .map(l -> l.getItem() + " " + plain(l.getQuantity()) + " " + l.getUnit()
                        + (l.getRate() == null ? "" : " at " + plain(l.getRate())))
                .collect(Collectors.joining(", "))
                + (order.getBoughtBy() == Buyer.CONTRACTOR ? ", bought by the contractor" : "");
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
                Root<Delivery> truck = recorded.from(Delivery.class);
                recorded.select(truck.get("id")).where(cb.equal(truck.get("line").get("order"), root),
                        cb.equal(truck.get("status"), DeliveryStatus.RECORDED));
                where.add(cb.exists(recorded));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<PurchaseOrder> page = orders.findAll(spec, params.pageable("createdAt", "id"));

        Map<Long, PurchaseOrder> loaded = new HashMap<>();
        orders.findByIdIn(page.getContent().stream().map(PurchaseOrder::getId).toList())
                .forEach(o -> loaded.put(o.getId(), o));
        Map<Long, BigDecimal> paid = paymentService.paidByOrder(projectId);
        Map<Long, BigDecimal> pending = paymentService.pendingByOrder(projectId);
        List<OrderLine> lines = loaded.values().stream().flatMap(o -> o.getLines().stream()).toList();
        var lineFiles = attachments.forOrderLines(lines.stream().map(OrderLine::getId).toList());
        var deliveryFiles = attachments.forDeliveries(lines.stream()
                .flatMap(l -> l.getDeliveries().stream()).map(Delivery::getId).toList());
        List<OrderResponse> items = page.getContent().stream()
                .map(o -> loaded.get(o.getId()))
                .map(o -> OrderResponse.from(o, money.seesMoney(projectId, o)
                        ? paymentService.forOrder(o, paid.getOrDefault(o.getId(), BigDecimal.ZERO),
                        pending.getOrDefault(o.getId(), BigDecimal.ZERO)) : null, null,
                        money.seesRates(projectId, o), lineFiles, deliveryFiles, siteFor(projectId, o)))
                .toList();
        return PageResponse.of(page, items, null);
    }

    /** One order with its lines, and its payments if the caller may see them. */
    @Transactional(readOnly = true)
    public OrderResponse get(Long projectId, Long orderId) {
        return detail(projectId, visibleOrder(projectId, orderId));
    }

    /**
     * The supplier takes the order. Those with RESPOND_ORDER (the owner, the supplier) may; so may whoever
     * placed it, when the supplier isn't on the app yet.
     *
     * @throws ApiException ACCESS_DENIED for anyone else
     */
    @Transactional
    public OrderResponse accept(Long projectId, Long orderId) {
        return accept(projectId, orderId, null);
    }

    /**
     * Same as {@link #accept(Long, Long)}, optionally with a new expected delivery date; a changed date is
     * recorded and the site is told.
     */
    @Transactional
    public OrderResponse accept(Long projectId, Long orderId, LocalDate expectedOn) {
        OrderResponse response = change(projectId, orderId, AuditAction.ACCEPTED, o -> {
            requireResponder(projectId, o);
            o.accept();
        });
        PurchaseOrder order = orders.getOrThrow(orderId, projectId);
        notifyCreator(order, NotificationType.ORDER_ACCEPTED,
                order.getSupplier().displayName() + " accepted order " + orderId);
        if (expectedOn != null && !expectedOn.equals(order.getExpectedOn())) {
            LocalDate before = order.getExpectedOn();
            order.expectOn(expectedOn);
            orders.flush();
            audit.record(projectId, AuditTarget.ORDER, orderId, AuditAction.UPDATED,
                    new Changes().field("expected", before, expectedOn).text());
            notifyCreator(order, NotificationType.ORDER_DATE_CHANGED,
                    order.getSupplier().displayName() + " will deliver order " + orderId + " on " + expectedOn);
            return detail(projectId, order);
        }
        return response;
    }

    /** The supplier can't supply. Same "who" rule as {@link #accept}. */
    @Transactional
    public OrderResponse reject(Long projectId, Long orderId) {
        OrderResponse response = change(projectId, orderId, AuditAction.REJECTED, o -> {
            requireResponder(projectId, o);
            o.reject();
        });
        PurchaseOrder order = orders.getOrThrow(orderId, projectId);
        notifyCreator(order, NotificationType.ORDER_REJECTED,
                order.getSupplier().displayName() + " can't supply order " + orderId);
        return response;
    }

    private void notifyCreator(PurchaseOrder order, NotificationType type, String title) {
        if (!order.getCreatedBy().equals(CurrentUser.id())) {
            notifications.notify(order.getCreatedBy(), type, title, link(order));
        }
    }

    private static Long supplierUser(PurchaseOrder order) {
        return order.getSupplier().getUser() == null ? null : order.getSupplier().getUser().getId();
    }

    /** App route to the order, used as an alert's link. */
    public static String link(PurchaseOrder order) {
        return "#/p/" + order.getProject().getId() + "/orders/" + order.getId();
    }

    /** "CEMENT 100 BAG, SAND 2 TRUCK" for alerts. */
    private static String summary(PurchaseOrder order) {
        return order.getLines().stream()
                .map(l -> (l.getItemName() != null ? l.getItemName() : l.getItem()) + " " + plain(l.getQuantity())
                        + " " + l.getUnit())
                .collect(Collectors.joining(", "));
    }

    private void requireResponder(Long projectId, PurchaseOrder order) {
        if (access.has(projectId, Permission.RESPOND_ORDER)) {
            return;
        }
        boolean supplierOnApp = order.getSupplier().getUser() != null && order.getSupplier().getUser().hasJoined();
        if (supplierOnApp || !CurrentUser.id().equals(order.getCreatedBy())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    @Transactional
    public OrderResponse cancel(Long projectId, Long orderId) {
        return change(projectId, orderId, AuditAction.CANCELLED, PurchaseOrder::cancel);
    }

    /**
     * Records one truck on a line (date defaults to today), with where the phone was and the bill if it
     * came along.
     *
     * @throws ApiException INVALID_LOCATION if only one of latitude and longitude is given; PROJECT_COMPLETED
     */
    @Transactional
    public OrderResponse recordDelivery(Long projectId, Long orderId, Long lineId, DeliveryRequest request) {
        if ((request.latitude() == null) != (request.longitude() == null)) {
            throw new ApiException(ErrorCode.INVALID_LOCATION);
        }
        projects.getOrThrow(projectId).requireNotCompleted();
        PurchaseOrder order = visibleOrder(projectId, orderId);
        Delivery delivery = order.recordDelivery(lineId, request.quantity(),
                request.deliveredOn() != null ? request.deliveredOn() : Dates.today(),
                request.latitude(), request.longitude());
        orders.flush();
        OrderLine line = delivery.getLine();
        audit.record(projectId, AuditTarget.DELIVERY, delivery.getId(), AuditAction.RECORDED,
                "order " + orderId + ": " + line.getItem() + " " + plain(delivery.getQuantity()) + " " + line.getUnit()
                        + " on " + delivery.getDeliveredOn()
                        + (delivery.getLatitude() == null ? ", no location"
                        : ", at " + delivery.getLatitude().toPlainString() + "," + delivery.getLongitude().toPlainString()));
        String billNo = Text.trimToNull(request.billNo());
        if (billNo != null) {
            setBill(projectId, order, line, billNo, request.billDate(), request.billAmount());
        }
        return detail(projectId, order);
    }

    /**
     * Changes one truck's quantity after a recount, e.g. to settle a dispute. The truck goes back to the
     * site for checking; the old and new quantity stay in the history.
     *
     * @throws ApiException DELIVERY_NOT_FOUND; INVALID_DELIVERY_STATE once confirmed; DELIVERY_EXCEEDS_ORDER
     */
    @Transactional
    public OrderResponse correctDelivery(Long projectId, Long orderId, Long deliveryId, BigDecimal quantity) {
        PurchaseOrder order = visibleOrder(projectId, orderId);
        BigDecimal before = order.delivery(deliveryId).getQuantity();
        order.correctDelivery(deliveryId, quantity);
        audit.record(projectId, AuditTarget.DELIVERY, deliveryId, AuditAction.CORRECTED,
                new Changes().field("quantity", before, quantity).text());
        orders.flush();
        return detail(projectId, order);
    }

    /**
     * Sets a line's bill number, date and amount (replacing what was there). Also when a truck comes with
     * its bill.
     *
     * @throws ApiException ACCESS_DENIED for an amount, if the caller may not see the order's rates (a
     *                      contractor's order on a material-supply job, for the owner side)
     */
    @Transactional
    public OrderResponse setBill(Long projectId, Long orderId, Long lineId, BillRequest request) {
        PurchaseOrder order = visibleOrder(projectId, orderId);
        setBill(projectId, order, order.line(lineId), request.billNo().trim(), request.billDate(), request.billAmount());
        return detail(projectId, order);
    }

    private void setBill(Long projectId, PurchaseOrder order, OrderLine line, String billNo, LocalDate billDate,
                         BigDecimal billAmount) {
        // A bill number and date aren't secret; an amount (new or one already there) is the buyer's.
        if (billAmount != null || line.getBillAmount() != null) {
            requireRates(projectId, order);
        }
        Changes changes = new Changes().field("no", line.getBillNo(), billNo).field("date", line.getBillDate(), billDate)
                .field("amount", line.getBillAmount(), billAmount);
        order.setBill(line.getId(), billNo, billDate, billAmount);
        orders.flush();
        audit.record(projectId, AuditTarget.ORDER_LINE, line.getId(), AuditAction.BILL_SET,
                "order " + order.getId() + " " + line.getItem() + ": " + changes.text());
    }

    /**
     * Site confirms (true) or disputes (false) one truck. Confirming needs at least one photo of the truck.
     * The owner may dispute a truck that was already confirmed (recorded as REJECTED in the history).
     *
     * @throws ApiException DELIVERY_NOT_FOUND; TRUCK_PHOTO_REQUIRED; INVALID_DELIVERY_STATE if already checked
     *                      (and not an owner rejecting a confirmed truck)
     */
    @Transactional
    public OrderResponse checkDelivery(Long projectId, Long orderId, Long deliveryId, boolean ok) {
        PurchaseOrder order = visibleOrder(projectId, orderId);
        Delivery delivery = order.delivery(deliveryId);
        if (ok && attachments.countByDeliveryIdAndRemovedAtIsNull(deliveryId) == 0) {
            throw new ApiException(ErrorCode.TRUCK_PHOTO_REQUIRED);
        }
        boolean wasConfirmed = delivery.getStatus() == DeliveryStatus.CONFIRMED;
        order.checkDelivery(deliveryId, ok, CurrentUser.id(), access.roleOf(projectId) == Role.OWNER);
        AuditAction action = ok ? AuditAction.CONFIRMED : wasConfirmed ? AuditAction.REJECTED : AuditAction.DISPUTED;
        audit.record(projectId, AuditTarget.DELIVERY, deliveryId, action,
                "order " + orderId + ": " + delivery.getLine().getItem() + " " + plain(delivery.getQuantity()) + " "
                        + delivery.getLine().getUnit() + (wasConfirmed ? ", after it was confirmed" : ""));
        if (!ok) {
            notifications.notify(supplierUser(order), NotificationType.DELIVERY_DISPUTED,
                    order.getProject().getName() + " disputed a truck on order " + orderId + ": "
                            + delivery.getLine().getItem() + " " + plain(delivery.getQuantity()) + " "
                            + delivery.getLine().getUnit(), link(order));
        }
        orders.flush();
        return detail(projectId, order);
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
                t[2] = t[2].add(line.confirmedQty());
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
        return orders.findByProjectIdAndStatusNotIn(projectId, DEAD).stream()
                .filter(o -> !o.isOpeningBalance())
                .toList();
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private OrderResponse change(Long projectId, Long orderId, AuditAction audited, Consumer<PurchaseOrder> action) {
        PurchaseOrder order = visibleOrder(projectId, orderId);
        action.accept(order);
        audit.record(projectId, AuditTarget.ORDER, orderId, audited);
        orders.flush();
        return detail(projectId, order);
    }

    /** "12.5" rather than "12.500", for audit details. */
    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private OrderResponse detail(Long projectId, PurchaseOrder order) {
        boolean seesMoney = money.seesMoney(projectId, order);
        boolean seesRates = money.seesRates(projectId, order);
        var lineFiles = attachments.forOrderLines(order.getLines().stream().map(OrderLine::getId).toList());
        var deliveryFiles = attachments.forDeliveries(order.getLines().stream()
                .flatMap(l -> l.getDeliveries().stream()).map(Delivery::getId).toList());
        OrderResponse.Site site = siteFor(projectId, order);
        return seesMoney
                ? OrderResponse.from(order, paymentService.forOrder(order),
                        paymentService.listForOrder(order.getId()), seesRates, lineFiles, deliveryFiles, site)
                : OrderResponse.from(order, null, null, seesRates, lineFiles, deliveryFiles, site);
    }

    /**
     * Where to deliver, for the order's own supplier once they've accepted: the site's address (site
     * details) and the phone of whoever placed the order. Nobody else gets it here.
     */
    private OrderResponse.Site siteFor(Long projectId, PurchaseOrder order) {
        if (!isSupplier(projectId) || !isOwn(order) || order.getStatus() == OrderStatus.PLACED
                || DEAD.contains(order.getStatus())) {
            return null;
        }
        Map<String, String> attrs = order.getProject().getAttributes();
        String address = java.util.stream.Stream.of(attrs.get("ADDRESS"), attrs.get("CITY"), attrs.get("PINCODE"))
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(", "));
        String phone = users.findById(order.getCreatedBy()).map(AppUser::getPhone).orElse(null);
        return new OrderResponse.Site(order.getProject().getName(), address.isEmpty() ? null : address, phone);
    }

    /**
     * The order, if the caller may see it: members see all, a supplier only their own (else 404).
     * Also used by attachments, so a supplier can't reach another supplier's photos or bills.
     */
    @Transactional(readOnly = true)
    public PurchaseOrder visibleOrder(Long projectId, Long orderId) {
        return requireVisible(projectId, orders.getOrThrow(orderId, projectId));
    }

    /** The order holding a truck, with the same visibility rule as {@link #visibleOrder}. */
    @Transactional(readOnly = true)
    public PurchaseOrder visibleOrderOfDelivery(Long projectId, Long deliveryId) {
        return requireVisible(projectId, orders.findByLines_Deliveries_IdAndProjectId(deliveryId, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.DELIVERY_NOT_FOUND)));
    }

    /** The order holding a line, with the same visibility rule as {@link #visibleOrder}. */
    @Transactional(readOnly = true)
    public PurchaseOrder visibleOrderOfLine(Long projectId, Long lineId) {
        return requireVisible(projectId, orders.findByLines_IdAndProjectId(lineId, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.ORDER_LINE_NOT_FOUND)));
    }

    /**
     * The order, if the caller may also see its rates and bills (see {@link MoneyAccess#seesRates}).
     * Used for bill files too.
     *
     * @throws ApiException ACCESS_DENIED otherwise
     */
    public PurchaseOrder requireRates(Long projectId, PurchaseOrder order) {
        if (!money.seesRates(projectId, order)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return order;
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
