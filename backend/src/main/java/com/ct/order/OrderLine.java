package com.ct.order;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One item on an order, with its delivery and bill tracking.
 *
 * <p>Deliveries add up in {@link #deliveredQty}; {@link #deliveredOn} is the latest one. A new delivery
 * resets the line to RECORDED, so the site checks it again.
 */
@Entity
@Table(name = "order_line")
public class OrderLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private PurchaseOrder order;

    /** Code from config key supply.items. */
    @Column(name = "item", nullable = false, length = 40)
    private String item;

    /** Code from config key supply.units. */
    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    /** Rupees per unit; null if not agreed yet. */
    @Column(name = "rate", precision = 12, scale = 2)
    private BigDecimal rate;

    @Column(name = "delivered_qty", nullable = false, precision = 12, scale = 3)
    private BigDecimal deliveredQty = BigDecimal.ZERO;

    @Column(name = "delivered_on")
    private LocalDate deliveredOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_status", nullable = false, length = 20)
    private DeliveryStatus deliveryStatus = DeliveryStatus.PENDING;

    @Column(name = "confirmed_by")
    private Long confirmedBy;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "bill_no", length = 60)
    private String billNo;

    @Column(name = "bill_date")
    private LocalDate billDate;

    protected OrderLine() {
        // for JPA
    }

    OrderLine(PurchaseOrder order, String item, String unit, BigDecimal quantity, BigDecimal rate) {
        this.order = order;
        this.item = item;
        this.unit = unit;
        this.quantity = quantity;
        this.rate = rate;
    }

    /**
     * Adds a delivery. The line goes back to RECORDED so the site confirms the new total.
     *
     * @throws ApiException DELIVERY_EXCEEDS_ORDER if the total would pass the ordered quantity
     */
    void recordDelivery(BigDecimal qty, LocalDate on) {
        BigDecimal total = deliveredQty.add(qty);
        if (total.compareTo(quantity) > 0) {
            throw new ApiException(ErrorCode.DELIVERY_EXCEEDS_ORDER);
        }
        deliveredQty = total;
        deliveredOn = on;
        deliveryStatus = DeliveryStatus.RECORDED;
        confirmedBy = null;
        confirmedAt = null;
    }

    /** Site confirms (true) or disputes (false) the recorded delivery. */
    void check(boolean ok, Long userId) {
        if (deliveryStatus != DeliveryStatus.RECORDED) {
            throw new ApiException(ErrorCode.INVALID_DELIVERY_STATE);
        }
        deliveryStatus = ok ? DeliveryStatus.CONFIRMED : DeliveryStatus.DISPUTED;
        confirmedBy = userId;
        confirmedAt = Instant.now();
    }

    void setBill(String billNo, LocalDate billDate) {
        this.billNo = billNo;
        this.billDate = billDate;
    }

    boolean isFullyDelivered() {
        return deliveredQty.compareTo(quantity) == 0;
    }

    /** quantity x rate, or null if no rate yet. */
    public BigDecimal amount() {
        return rate == null ? null : quantity.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    public PurchaseOrder getOrder() {
        return order;
    }

    public String getItem() {
        return item;
    }

    public String getUnit() {
        return unit;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getDeliveredQty() {
        return deliveredQty;
    }

    public LocalDate getDeliveredOn() {
        return deliveredOn;
    }

    public DeliveryStatus getDeliveryStatus() {
        return deliveryStatus;
    }

    public Long getConfirmedBy() {
        return confirmedBy;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public String getBillNo() {
        return billNo;
    }

    public LocalDate getBillDate() {
        return billDate;
    }
}
