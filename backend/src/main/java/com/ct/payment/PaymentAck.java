package com.ct.payment;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * The supplier's answer on a payment recorded against their order. No row = not answered yet. Only
 * NOT_RECEIVED may later become CONFIRMED; a confirmed payment stays confirmed.
 */
@Entity
@Table(name = "payment_ack")
public class PaymentAck extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, unique = true)
    private Payment payment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AckStatus status;

    @Column(name = "note", length = 500)
    private String note;

    protected PaymentAck() {
        // for JPA
    }

    public PaymentAck(Payment payment, AckStatus status, String note) {
        this.payment = payment;
        this.status = status;
        this.note = note;
    }

    public void change(AckStatus newStatus, String newNote) {
        this.status = newStatus;
        this.note = newNote;
    }

    public Payment getPayment() {
        return payment;
    }

    public AckStatus getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }
}
