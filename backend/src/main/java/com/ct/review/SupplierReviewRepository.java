package com.ct.review;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SupplierReviewRepository extends JpaRepository<SupplierReview, Long> {

    /** Newest first, with the order and its project for the "site" line. */
    @EntityGraph(attributePaths = {"order", "order.project"})
    List<SupplierReview> findBySupplierIdOrderByIdDesc(Long supplierId);

    List<SupplierReview> findBySupplierIdIn(Collection<Long> supplierIds);

    Optional<SupplierReview> findByOrderIdAndCreatedBy(Long orderId, Long createdBy);

    Optional<SupplierReview> findByIdAndSupplierId(Long id, Long supplierId);
}
