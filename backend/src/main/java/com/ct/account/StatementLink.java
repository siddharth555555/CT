package com.ct.account;

import com.ct.common.BaseEntity;
import com.ct.order.Buyer;
import com.ct.supplier.Supplier;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * A read-only statement of one dealer's account that its maker shares (e.g. on WhatsApp); no login needed
 * until {@link #expiresAt}. It covers, on each listed site, the maker's money side as it was when made.
 */
@Entity
@Table(name = "statement_link")
public class StatementLink extends BaseEntity {

    @Column(name = "token", nullable = false, unique = true, length = 64)
    private String token;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Project id -> whose orders on it the statement shows. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "statement_link_project", joinColumns = @JoinColumn(name = "statement_link_id"))
    @MapKeyColumn(name = "project_id")
    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, length = 20)
    private Map<Long, Buyer> sides = new HashMap<>();

    protected StatementLink() {
        // for JPA
    }

    public StatementLink(String token, Supplier supplier, Instant expiresAt, Map<Long, Buyer> sides) {
        this.token = token;
        this.supplier = supplier;
        this.expiresAt = expiresAt;
        this.sides.putAll(sides);
    }

    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }

    public String getToken() {
        return token;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Map<Long, Buyer> getSides() {
        return sides;
    }
}
