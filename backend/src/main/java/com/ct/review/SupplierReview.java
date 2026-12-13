package com.ct.review;

import com.ct.common.BaseEntity;
import com.ct.order.PurchaseOrder;
import com.ct.supplier.Supplier;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A buyer's 1 to 5 star rating of a supplier on one order that had a delivery. One per order and reviewer
 * (createdBy); the reviewer may change it, the supplier may reply once.
 */
@Entity
@Table(name = "supplier_review")
public class SupplierReview extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private PurchaseOrder order;

    @Column(name = "rating", nullable = false)
    private int rating;

    @Column(name = "comment", length = 300)
    private String comment;

    @Column(name = "reply", length = 300)
    private String reply;

    @Column(name = "replied_at")
    private Instant repliedAt;

    protected SupplierReview() {
        // for JPA
    }

    public SupplierReview(PurchaseOrder order, int rating, String comment) {
        this.supplier = order.getSupplier();
        this.order = order;
        this.rating = rating;
        this.comment = comment;
    }

    public void change(int newRating, String newComment) {
        this.rating = newRating;
        this.comment = newComment;
    }

    public void reply(String text) {
        this.reply = text;
        this.repliedAt = Instant.now();
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public PurchaseOrder getOrder() {
        return order;
    }

    public int getRating() {
        return rating;
    }

    public String getComment() {
        return comment;
    }

    public String getReply() {
        return reply;
    }

    public Instant getRepliedAt() {
        return repliedAt;
    }
}
