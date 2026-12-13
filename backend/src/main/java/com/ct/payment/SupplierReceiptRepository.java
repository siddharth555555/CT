package com.ct.payment;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupplierReceiptRepository extends JpaRepository<SupplierReceipt, Long> {

    @EntityGraph(attributePaths = {"order", "supplier"})
    List<SupplierReceipt> findByProjectIdOrderByIdDesc(Long projectId);

    @EntityGraph(attributePaths = {"order", "project"})
    List<SupplierReceipt> findBySupplierIdOrderByIdDesc(Long supplierId);

    Optional<SupplierReceipt> findByIdAndProjectId(Long id, Long projectId);
}
