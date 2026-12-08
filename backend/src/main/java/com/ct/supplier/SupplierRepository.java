package com.ct.supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByPhone(String phone);

    Optional<Supplier> findByUserId(Long userId);
}
