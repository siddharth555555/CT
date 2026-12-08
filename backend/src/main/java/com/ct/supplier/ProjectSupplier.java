package com.ct.supplier;

import com.ct.common.BaseEntity;
import com.ct.project.Project;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * A supplier used on a project, with the items they supply there.
 * Removing sets removedAt instead of deleting, like project members.
 */
@Entity
@Table(name = "project_supplier")
public class ProjectSupplier extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    /** Item codes from config key supply.items. Only ever added to (merged). */
    @ElementCollection
    @CollectionTable(name = "project_supplier_item", joinColumns = @JoinColumn(name = "project_supplier_id"))
    @Column(name = "item", nullable = false, length = 40)
    private Set<String> items = new HashSet<>();

    @Column(name = "removed_at")
    private Instant removedAt;

    protected ProjectSupplier() {
        // for JPA
    }

    public ProjectSupplier(Project project, Supplier supplier) {
        this.project = project;
        this.supplier = supplier;
    }

    public Project getProject() {
        return project;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public Set<String> getItems() {
        return items;
    }

    public boolean isActive() {
        return removedAt == null;
    }

    /** Adds items to the existing list; nothing is dropped. */
    public void mergeItems(Collection<String> newItems) {
        items.addAll(newItems);
    }

    public void remove() {
        this.removedAt = Instant.now();
    }

    public void reactivate() {
        this.removedAt = null;
    }
}
