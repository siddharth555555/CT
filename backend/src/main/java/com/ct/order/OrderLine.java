package com.ct.order;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.hibernate.annotations.BatchSize;

/**
 * One item on an order, with its trucks (deliveries) and the dealer's bill.
 *
 * <p>{@link #deliveredQty} is the total of the line's trucks and can't pass the ordered quantity. The
 * line's delivery status is worked out from its trucks: PENDING with none, DISPUTED if any is disputed,
 * else RECORDED if any waits for the site, else CONFIRMED.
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

    /** The supplier's own name for it (from their catalog), e.g. "UltraTech PPC 53 grade"; may be null. */
    @Column(name = "item_name", length = 120)
    private String itemName;

    /** Code from config key supply.units. */
    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    /** Rupees per unit, GST included; null if not agreed yet. */
    @Column(name = "rate", precision = 12, scale = 2)
    private BigDecimal rate;

    @Column(name = "delivered_qty", nullable = false, precision = 12, scale = 3)
    private BigDecimal deliveredQty = BigDecimal.ZERO;

    @Column(name = "bill_no", length = 60)
    private String billNo;

    @Column(name = "bill_date")
    private LocalDate billDate;

    /** The bill's total in rupees as written on it; null until known. */
    @Column(name = "bill_amount", precision = 14, scale = 2)
    private BigDecimal billAmount;

    /** Loaded for a whole page of lines at once (no N+1 when listing orders). */
    @OneToMany(mappedBy = "line", cascade = CascadeType.ALL)
    @OrderBy("id")
    @BatchSize(size = 100)
    private List<Delivery> deliveries = new ArrayList<>();

    protected OrderLine() {
        // for JPA
    }

    OrderLine(PurchaseOrder order, String item, String itemName, String unit, BigDecimal quantity, BigDecimal rate) {
        this.order = order;
        this.item = item;
        this.itemName = itemName;
        this.unit = unit;
        this.quantity = quantity;
        this.rate = rate;
    }

    /**
     * Adds a truck. It waits for the site's check.
     *
     * @throws ApiException DELIVERY_EXCEEDS_ORDER if the total would pass the ordered quantity
     */
    Delivery recordDelivery(BigDecimal qty, LocalDate on, BigDecimal latitude, BigDecimal longitude) {
        requireWithinOrder(deliveredQty.add(qty));
        Delivery delivery = new Delivery(this, qty, on, latitude, longitude);
        deliveries.add(delivery);
        deliveredQty = deliveredQty.add(qty);
        return delivery;
    }

    /**
     * Changes one truck's quantity after a recount; it goes back to the site for checking.
     *
     * @throws ApiException INVALID_DELIVERY_STATE once confirmed; DELIVERY_EXCEEDS_ORDER if the new total
     *                      would pass the ordered quantity
     */
    void correctDelivery(Delivery delivery, BigDecimal newQty) {
        BigDecimal total = deliveredQty.subtract(delivery.getQuantity()).add(newQty);
        requireWithinOrder(total);
        delivery.correct(newQty);
        deliveredQty = total;
    }

    private void requireWithinOrder(BigDecimal total) {
        if (total.compareTo(quantity) > 0) {
            throw new ApiException(ErrorCode.DELIVERY_EXCEEDS_ORDER);
        }
    }

    void setBill(String billNo, LocalDate billDate, BigDecimal billAmount) {
        this.billNo = billNo;
        this.billDate = billDate;
        this.billAmount = billAmount;
    }

    boolean isFullyDelivered() {
        return deliveredQty.compareTo(quantity) == 0;
    }

    /** quantity x rate, or null if no rate yet. */
    public BigDecimal amount() {
        return rate == null ? null : quantity.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** What has arrived so far is worth: delivered x rate, or null if no rate yet. */
    public BigDecimal deliveredAmount() {
        return rate == null ? null : deliveredQty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** Whether the bill asks for more than the delivered value (both must be known). */
    public boolean isBillAboveDelivered() {
        BigDecimal delivered = deliveredAmount();
        return billAmount != null && delivered != null && billAmount.compareTo(delivered) > 0;
    }

    /** Worked out from the trucks; see the class comment. */
    public DeliveryStatus getDeliveryStatus() {
        if (deliveries.isEmpty()) {
            return DeliveryStatus.PENDING;
        }
        if (deliveries.stream().anyMatch(d -> d.getStatus() == DeliveryStatus.DISPUTED)) {
            return DeliveryStatus.DISPUTED;
        }
        return deliveries.stream().anyMatch(d -> d.getStatus() == DeliveryStatus.RECORDED)
                ? DeliveryStatus.RECORDED : DeliveryStatus.CONFIRMED;
    }

    /** Date of the latest truck, or null with none. */
    public LocalDate getDeliveredOn() {
        return deliveries.stream().map(Delivery::getDeliveredOn).max(Comparator.naturalOrder()).orElse(null);
    }

    /** Total of the trucks the site confirmed. */
    public BigDecimal confirmedQty() {
        return deliveries.stream().filter(d -> d.getStatus() == DeliveryStatus.CONFIRMED)
                .map(Delivery::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** One of this line's trucks, or null. */
    Delivery delivery(Long deliveryId) {
        return deliveries.stream().filter(d -> d.getId().equals(deliveryId)).findFirst().orElse(null);
    }

    public PurchaseOrder getOrder() {
        return order;
    }

    public String getItemName() {
        return itemName;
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

    public String getBillNo() {
        return billNo;
    }

    public LocalDate getBillDate() {
        return billDate;
    }

    public BigDecimal getBillAmount() {
        return billAmount;
    }

    public List<Delivery> getDeliveries() {
        return deliveries;
    }
}
