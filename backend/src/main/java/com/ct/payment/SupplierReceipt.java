package com.ct.payment;

import com.ct.common.BaseEntity;
import com.ct.order.PurchaseOrder;
import com.ct.project.Project;
import com.ct.supplier.Supplier;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Money a supplier says they received on an order that the site hasn't recorded. It counts only when the
 * paying side confirms it, which creates a normal, already confirmed {@link Payment}.
 */
@Entity
@Table(name = "supplier_receipt")
public class SupplierReceipt extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private PurchaseOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "received_on", nullable = false)
    private LocalDate receivedOn;

    @Column(name = "mode", nullable = false, length = 30)
    private String mode;

    @Column(name = "reference", length = 100)
    private String reference;

    @Column(name = "note", length = 500)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReceiptStatus status = ReceiptStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    protected SupplierReceipt() {
        // for JPA
    }

    public SupplierReceipt(PurchaseOrder order, BigDecimal amount, LocalDate receivedOn, String mode,
                           String reference, String note) {
        this.project = order.getProject();
        this.order = order;
        this.supplier = order.getSupplier();
        this.amount = amount;
        this.receivedOn = receivedOn;
        this.mode = mode;
        this.reference = reference;
        this.note = note;
    }

    public void confirm(Payment created) {
        this.status = ReceiptStatus.CONFIRMED;
        this.payment = created;
    }

    public void reject(String why) {
        this.status = ReceiptStatus.REJECTED;
        this.decisionNote = why;
    }

    public Project getProject() {
        return project;
    }

    public PurchaseOrder getOrder() {
        return order;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getReceivedOn() {
        return receivedOn;
    }

    public String getMode() {
        return mode;
    }

    public String getReference() {
        return reference;
    }

    public String getNote() {
        return note;
    }

    public ReceiptStatus getStatus() {
        return status;
    }

    public Payment getPayment() {
        return payment;
    }

    public String getDecisionNote() {
        return decisionNote;
    }
}
