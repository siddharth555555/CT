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

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderLine> lines = new ArrayList<>();

    protected PurchaseOrder() {
        // for JPA
    }

    public PurchaseOrder(Project project, Supplier supplier, String notes) {
        this.project = project;
        this.supplier = supplier;
        this.notes = notes;
    }

    public void addLine(String item, String unit, BigDecimal quantity, BigDecimal rate) {
        lines.add(new OrderLine(this, item, unit, quantity, rate));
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

    /** Adds a delivery to a line and moves the order to PARTLY_DELIVERED or DELIVERED. */
    public void recordDelivery(Long lineId, BigDecimal qty, LocalDate on) {
        requireStatus(OrderStatus.ACCEPTED, OrderStatus.PARTLY_DELIVERED);
        line(lineId).recordDelivery(qty, on);
        status = lines.stream().allMatch(OrderLine::isFullyDelivered)
                ? OrderStatus.DELIVERED : OrderStatus.PARTLY_DELIVERED;
    }

    /** Site confirms (true) or disputes (false) a line's recorded delivery. */
    public void checkDelivery(Long lineId, boolean ok, Long userId) {
        line(lineId).check(ok, userId);
    }

    public void setBill(Long lineId, String billNo, LocalDate billDate) {
        requireStatus(OrderStatus.ACCEPTED, OrderStatus.PARTLY_DELIVERED, OrderStatus.DELIVERED);
        line(lineId).setBill(billNo, billDate);
    }

    /** Whether payments can still be recorded against this order. */
    public boolean isPayable() {
        return status != OrderStatus.REJECTED && status != OrderStatus.CANCELLED;
    }

    /** Whether anything has been delivered yet. */
    public boolean hasDeliveries() {
        return status == OrderStatus.PARTLY_DELIVERED || status == OrderStatus.DELIVERED;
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

    public Project getProject() {
        return project;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getNotes() {
        return notes;
    }

    public List<OrderLine> getLines() {
        return lines;
    }
}
