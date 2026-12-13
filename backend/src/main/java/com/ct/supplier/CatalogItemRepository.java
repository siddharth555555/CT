package com.ct.supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Catalog items; "active" ones are the ones on show. */
public interface CatalogItemRepository extends JpaRepository<CatalogItem, Long> {

    List<CatalogItem> findBySupplierIdAndActiveTrueOrderByCategoryAscNameAsc(Long supplierId);

    /** Active items of many suppliers at once, for marketplace cards. */
    List<CatalogItem> findBySupplierIdInAndActiveTrue(Collection<Long> supplierIds);

    Optional<CatalogItem> findByIdAndSupplierIdAndActiveTrue(Long id, Long supplierId);

    long countBySupplierIdAndActiveTrue(Long supplierId);
}
