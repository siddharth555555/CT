package com.ct.supplier;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * "Active" means {@code removedAt IS NULL}. Entity graphs load related rows in the same query.
 */
public interface ProjectSupplierRepository extends JpaRepository<ProjectSupplier, Long> {

    /** Any link row, active or removed; used to merge items or bring back a removed supplier. */
    Optional<ProjectSupplier> findByProjectIdAndSupplierId(Long projectId, Long supplierId);

    /** Suppliers of a project, oldest first. */
    @EntityGraph(attributePaths = {"supplier", "items"})
    List<ProjectSupplier> findByProjectIdAndRemovedAtIsNullOrderByIdAsc(Long projectId);

    /** Projects a supplier is active on, oldest first, with this project's items. */
    @EntityGraph(attributePaths = {"project", "items"})
    List<ProjectSupplier> findBySupplierIdAndRemovedAtIsNullOrderByIdAsc(Long supplierId);

    /** Projects where this user is an active supplier; used for GET /projects. */
    @EntityGraph(attributePaths = "project")
    List<ProjectSupplier> findBySupplierUserIdAndRemovedAtIsNullOrderByIdAsc(Long userId);

    /** Used by the permission check: is this user a supplier on this project? */
    boolean existsByProjectIdAndSupplierUserIdAndRemovedAtIsNull(Long projectId, Long userId);
}
