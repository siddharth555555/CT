package com.ct.supplier;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Suppliers, one per phone, shared across sites. */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByPhone(String phone);

    Optional<Supplier> findByUserId(Long userId);

    /** Published pages that no admin has hidden: the marketplace. */
    @EntityGraph(attributePaths = "pincodes")
    List<Supplier> findByListedAtIsNotNullAndHiddenAtIsNull();

    /** Every supplier with a page of their own (business name set), newest first: for CT admin. */
    List<Supplier> findByBusinessNameIsNotNullOrderByIdDesc();
}
