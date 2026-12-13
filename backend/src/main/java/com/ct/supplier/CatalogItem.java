package com.ct.supplier;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * One item in a supplier's own catalog: their own name for it ("UltraTech PPC 53 grade") in one CT category
 * (config supply.items), with unit and rate. Search works by category. Removing sets {@link #active} false,
 * so orders placed from it keep their history; updatedAt tells buyers how fresh the rate is.
 */
@Entity
@Table(name = "catalog_item")
public class CatalogItem extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(name = "category", nullable = false, length = 40)
    private String category;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    /** Code from config supply.units. */
    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    /** Rupees per unit, GST included; null = "ask for rate". */
    @Column(name = "rate", precision = 12, scale = 2)
    private BigDecimal rate;

    @Column(name = "min_qty", precision = 12, scale = 3)
    private BigDecimal minQty;

    @Column(name = "delivery_note", length = 200)
    private String deliveryNote;

    /** Overrides the supplier's typical delivery time for this item; null = the supplier's. */
    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    protected CatalogItem() {
        // for JPA
    }

    public CatalogItem(Supplier supplier) {
        this.supplier = supplier;
    }

    public void update(String category, String name, String unit, BigDecimal rate, BigDecimal minQty,
                       String deliveryNote, Integer leadTimeDays) {
        this.category = category;
        this.name = name;
        this.unit = unit;
        this.rate = rate;
        this.minQty = minQty;
        this.deliveryNote = deliveryNote;
        this.leadTimeDays = leadTimeDays;
    }

    public void remove() {
        this.active = false;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public String getCategory() {
        return category;
    }

    public String getName() {
        return name;
    }

    public String getUnit() {
        return unit;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getMinQty() {
        return minQty;
    }

    public String getDeliveryNote() {
        return deliveryNote;
    }

    public Integer getLeadTimeDays() {
        return leadTimeDays;
    }

    public boolean isActive() {
        return active;
    }
}
