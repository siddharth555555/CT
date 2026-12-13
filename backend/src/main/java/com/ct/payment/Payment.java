package com.ct.payment;

import com.ct.common.BaseEntity;
import com.ct.milestone.Milestone;
import com.ct.order.PurchaseOrder;
import com.ct.project.Project;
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
 * Money paid out: against an order (supplier) or a milestone (contractor), never both.
 * Rows are never edited or deleted; createdBy says who recorded it.
 */
@Entity
@Table(name = "payment")
public class Payment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private PurchaseOrder order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "milestone_id")
    private Milestone milestone;

    /** In rupees. */
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "paid_on", nullable = false)
    private LocalDate paidOn;

    /** Code from config key payment.modes, e.g. UPI. */
    @Column(name = "mode", nullable = false, length = 30)
    private String mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private PaymentKind kind;

    /** UTR, cheque number, etc. */
    @Column(name = "reference", length = 100)
    private String reference;

    @Column(name = "note", length = 500)
    private String note;

    /** Shared by the per-order parts of one lump sum. */
    @Column(name = "batch_id", length = 36)
    private String batchId;

    protected Payment() {
        // for JPA
    }

    public Payment(Project project, PurchaseOrder order, Milestone milestone, BigDecimal amount, LocalDate paidOn,
                   String mode, PaymentKind kind, String reference, String note) {
        this.project = project;
        this.order = order;
        this.milestone = milestone;
        this.amount = amount;
        this.paidOn = paidOn;
        this.mode = mode;
        this.kind = kind;
        this.reference = reference;
        this.note = note;
    }

    /** Marks this as one part of a lump sum. */
    public void partOf(String batch) {
        this.batchId = batch;
    }

    public String getBatchId() {
        return batchId;
    }

    public Project getProject() {
        return project;
    }

    public PurchaseOrder getOrder() {
        return order;
    }

    public Milestone getMilestone() {
        return milestone;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }

    public String getMode() {
        return mode;
    }

    public PaymentKind getKind() {
        return kind;
    }

    public String getReference() {
        return reference;
    }

    public String getNote() {
        return note;
    }
}
