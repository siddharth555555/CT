package com.ct.order;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import com.ct.project.Project;
import com.ct.supplier.Supplier;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * An order placed with one of the project's suppliers. Lines carry the items, deliveries and bills;
 * payments against the order are in the payment table.
 */
@Entity
@Table(name = "purchase_order")
public class PurchaseOrder extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PLACED;

    @Column(name = "notes", length = 500)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "bought_by", nullable = false, length = 20)
    private Buyer boughtBy = Buyer.OWNER;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderLine> lines = new ArrayList<>();

    @Column(name = "expected_on")
    private LocalDate expectedOn;

    @Column(name = "opening_balance", nullable = false)
    private boolean openingBalance;

    protected PurchaseOrder() {
        // for JPA
    }

    public PurchaseOrder(Project project, Supplier supplier, Buyer boughtBy, String notes) {
        this.project = project;
        this.supplier = supplier;
        this.boughtBy = boughtBy;
        this.notes = notes;
    }

    public void addLine(String item, String itemName, String unit, BigDecimal quantity, BigDecimal rate) {
        lines.add(new OrderLine(this, item, itemName, unit, quantity, rate));
    }

    /** When the supplier expects to deliver; set on placing, may change on accepting. */
    public void expectOn(LocalDate date) {
        this.expectedOn = date;
    }

    /**
     * Makes this the opening balance a firm brings in for a dealer: one line, already delivered. It counts
     * only for money (balances, lump sums), never for stock or alerts.
     */
    public void markOpeningBalance() {
        this.openingBalance = true;
        this.status = OrderStatus.DELIVERED;
    }

    /** Accepted but not fully delivered, and the expected date has passed. */
    public boolean isLate(LocalDate today) {
        return expectedOn != null && expectedOn.isBefore(today)
                && (status == OrderStatus.ACCEPTED || status == OrderStatus.PARTLY_DELIVERED);
    }

    /** Supplier (or a member on their behalf) takes the order. */
    public void accept() {
        requireStatus(OrderStatus.PLACED);
        status = OrderStatus.ACCEPTED;
    }

    /** Supplier turns the order down. */
    public void reject() {
        requireStatus(OrderStatus.PLACED);
        status = OrderStatus.REJECTED;
    }

    /** Buyer cancels before anything is delivered. */
    public void cancel() {
        requireStatus(OrderStatus.PLACED, OrderStatus.ACCEPTED);
        status = OrderStatus.CANCELLED;
    }

    /**
     * Adds a truck to a line and moves the order to PARTLY_DELIVERED or DELIVERED.
     *
     * @throws ApiException INVALID_ORDER_STATE unless ACCEPTED or PARTLY_DELIVERED
     */
    public Delivery recordDelivery(Long lineId, BigDecimal qty, LocalDate on, BigDecimal latitude,
                                   BigDecimal longitude) {
        requireStatus(OrderStatus.ACCEPTED, OrderStatus.PARTLY_DELIVERED);
        Delivery delivery = line(lineId).recordDelivery(qty, on, latitude, longitude);
        updateDeliveryStatus();
        return delivery;
    }

    /**
     * Changes a truck's quantity after a recount (not once confirmed); the truck waits for the site again.
     *
     * @throws ApiException INVALID_ORDER_STATE if the order was turned down or cancelled
     */
    public void correctDelivery(Long deliveryId, BigDecimal qty) {
        requireStatus(OrderStatus.PARTLY_DELIVERED, OrderStatus.DELIVERED);
        Delivery delivery = delivery(deliveryId);
        delivery.getLine().correctDelivery(delivery, qty);
        updateDeliveryStatus();
    }

    /** Site confirms (true) or disputes (false) one truck. */
    public void checkDelivery(Long deliveryId, boolean ok, Long userId, boolean byOwner) {
        delivery(deliveryId).check(ok, userId, byOwner);
    }

    public void setBill(Long lineId, String billNo, LocalDate billDate, BigDecimal billAmount) {
        requireStatus(OrderStatus.ACCEPTED, OrderStatus.PARTLY_DELIVERED, OrderStatus.DELIVERED);
        line(lineId).setBill(billNo, billDate, billAmount);
    }

    private void updateDeliveryStatus() {
        status = lines.stream().allMatch(OrderLine::isFullyDelivered)
                ? OrderStatus.DELIVERED : OrderStatus.PARTLY_DELIVERED;
    }

    /** Whether payments can still be recorded against this order. */
    public boolean isPayable() {
        return status != OrderStatus.REJECTED && status != OrderStatus.CANCELLED;
    }

    /** Whether anything has been delivered yet. */
    public boolean hasDeliveries() {
        return status == OrderStatus.PARTLY_DELIVERED || status == OrderStatus.DELIVERED;
    }

    /**
     * What has arrived so far is worth (delivered x rate over lines with a rate). An opening balance counts
     * in full, as if delivered.
     */
    public BigDecimal deliveredValue() {
        if (openingBalance) {
            return total() == null ? BigDecimal.ZERO : total();
        }
        return lines.stream().map(OrderLine::deliveredAmount).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Sum of line amounts, or null if any line has no rate yet. */
    public BigDecimal total() {
        BigDecimal sum = BigDecimal.ZERO;
        for (OrderLine line : lines) {
            if (line.amount() == null) {
                return null;
            }
            sum = sum.add(line.amount());
        }
        return sum;
    }

    /** Total of the bill amounts entered on its lines, or null if none has one. */
    public BigDecimal billed() {
        return lines.stream().map(OrderLine::getBillAmount).filter(Objects::nonNull)
                .reduce(BigDecimal::add).orElse(null);
    }

    /** One of this order's trucks, or DELIVERY_NOT_FOUND. */
    public Delivery delivery(Long deliveryId) {
        for (OrderLine line : lines) {
            Delivery delivery = line.delivery(deliveryId);
            if (delivery != null) {
                return delivery;
            }
        }
        throw new ApiException(ErrorCode.DELIVERY_NOT_FOUND);
    }

    /** One of this order's lines, or ORDER_LINE_NOT_FOUND. */
    public OrderLine line(Long lineId) {
        return lines.stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.ORDER_LINE_NOT_FOUND));
    }

    private void requireStatus(OrderStatus... allowed) {
        for (OrderStatus s : allowed) {
            if (status == s) {
                return;
            }
        }
        throw new ApiException(ErrorCode.INVALID_ORDER_STATE);
    }

    public LocalDate getExpectedOn() {
        return expectedOn;
    }

    public boolean isOpeningBalance() {
        return openingBalance;
    }

    public Project getProject() {
        return project;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Buyer getBoughtBy() {
        return boughtBy;
    }

    public String getNotes() {
        return notes;
    }

    public List<OrderLine> getLines() {
        return lines;
    }
}
