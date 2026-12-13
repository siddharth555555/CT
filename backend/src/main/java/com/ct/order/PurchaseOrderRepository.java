package com.ct.order;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Filtered lists page on orders alone, then load supplier and lines for that page in one query. */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>,
        JpaSpecificationExecutor<PurchaseOrder> {

    /** Orders by id with supplier and lines, for the rows of a page (paging itself can't fetch lines). */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    List<PurchaseOrder> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"supplier", "lines"})
    Optional<PurchaseOrder> findByIdAndProjectId(Long id, Long projectId);

    /** The order holding a line, within a project. */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    Optional<PurchaseOrder> findByLines_IdAndProjectId(Long lineId, Long projectId);

    /** The order holding a truck, within a project. */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    Optional<PurchaseOrder> findByLines_Deliveries_IdAndProjectId(Long deliveryId, Long projectId);

    /** Orders whose lines count towards stock (with supplier, for alerts and the daily summary). */
    @EntityGraph(attributePaths = {"supplier", "lines"})
    List<PurchaseOrder> findByProjectIdAndStatusNotIn(Long projectId, Collection<OrderStatus> excluded);

    /** A supplier's orders on every site, oldest first, for dealer accounts and the supplier's own tally. */
    @EntityGraph(attributePaths = {"project", "supplier", "lines"})
    List<PurchaseOrder> findBySupplierIdAndStatusNotInOrderByIdAsc(Long supplierId, Collection<OrderStatus> excluded);

    /** Orders of these sites, oldest first, for the buyer's dealer accounts. */
    @EntityGraph(attributePaths = {"project", "supplier", "lines"})
    List<PurchaseOrder> findByProjectIdInAndStatusNotInOrderByIdAsc(Collection<Long> projectIds,
                                                                    Collection<OrderStatus> excluded);

    /** An order of this project, or ORDER_NOT_FOUND (also when it belongs to another project). */
    default PurchaseOrder getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId).orElseThrow(() -> new ApiException(ErrorCode.ORDER_NOT_FOUND));
    }
}
