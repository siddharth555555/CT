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
import java.time.Instant;
import java.time.LocalDate;

/**
 * One truck unloading against an order line (roadmap F16). The site confirms or disputes each truck on its
 * own; a disputed truck can be corrected, which sends it back for checking. Status is RECORDED, CONFIRMED
 * or DISPUTED (never PENDING, which only describes a line with no trucks yet).
 */
@Entity
@Table(name = "delivery")
public class Delivery extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_line_id", nullable = false)
    private OrderLine line;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "delivered_on", nullable = false)
    private LocalDate deliveredOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DeliveryStatus status = DeliveryStatus.RECORDED;

    @Column(name = "checked_by")
    private Long checkedBy;

    @Column(name = "checked_at")
    private Instant checkedAt;

    /** Where the phone was when the truck was recorded; both or neither. */
    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    protected Delivery() {
        // for JPA
    }

    Delivery(OrderLine line, BigDecimal quantity, LocalDate deliveredOn, BigDecimal latitude, BigDecimal longitude) {
        this.line = line;
        this.quantity = quantity;
        this.deliveredOn = deliveredOn;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /**
     * Site confirms (true) or disputes (false) a RECORDED truck. The owner may also dispute (reject) a truck
     * already CONFIRMED, e.g. one a supervisor passed by mistake; it then counts as disputed again.
     */
    void check(boolean ok, Long userId, boolean byOwner) {
        boolean ownerReject = !ok && byOwner && status == DeliveryStatus.CONFIRMED;
        if (status != DeliveryStatus.RECORDED && !ownerReject) {
            throw new ApiException(ErrorCode.INVALID_DELIVERY_STATE);
        }
        status = ok ? DeliveryStatus.CONFIRMED : DeliveryStatus.DISPUTED;
        checkedBy = userId;
        checkedAt = Instant.now();
    }

    /** New quantity after a recount; the truck goes back to the site for checking. Not once confirmed. */
    void correct(BigDecimal newQuantity) {
        if (status == DeliveryStatus.CONFIRMED) {
            throw new ApiException(ErrorCode.INVALID_DELIVERY_STATE);
        }
        quantity = newQuantity;
        status = DeliveryStatus.RECORDED;
        checkedBy = null;
        checkedAt = null;
    }

    public OrderLine getLine() {
        return line;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public LocalDate getDeliveredOn() {
        return deliveredOn;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public Long getCheckedBy() {
        return checkedBy;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }
}
