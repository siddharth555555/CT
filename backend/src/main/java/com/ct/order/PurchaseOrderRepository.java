package com.ct.order;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Lists load supplier and lines in the same query. */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    /** All orders of a project, newest first. */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    List<PurchaseOrder> findByProjectIdOrderByIdDesc(Long projectId);

    /** One supplier's orders on a project, newest first. */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    List<PurchaseOrder> findByProjectIdAndSupplierUserIdOrderByIdDesc(Long projectId, Long userId);

    @EntityGraph(attributePaths = {"supplier", "lines"})
    Optional<PurchaseOrder> findByIdAndProjectId(Long id, Long projectId);

    /** Orders whose lines count towards stock. */
    @EntityGraph(attributePaths = "lines")
    List<PurchaseOrder> findByProjectIdAndStatusNotIn(Long projectId, Collection<OrderStatus> excluded);

    /** An order of this project, or ORDER_NOT_FOUND (also when it belongs to another project). */
    default PurchaseOrder getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId).orElseThrow(() -> new ApiException(ErrorCode.ORDER_NOT_FOUND));
    }
}
