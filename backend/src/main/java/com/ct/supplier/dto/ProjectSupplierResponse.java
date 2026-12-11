package com.ct.supplier.dto;

import com.ct.supplier.ProjectSupplier;
import com.ct.supplier.Supplier;

import java.time.Instant;
import java.util.List;

/**
 * A supplier as seen by one project.
 *
 * @param items      what they supply on this project only, sorted
 * @param joined     whether the supplier has logged in at least once (else only invited, a contact)
 * @param addedAt    when they were first added to this project
 */
public record ProjectSupplierResponse(Long supplierId, String phone, String name, List<String> items,
                                      boolean joined, Instant addedAt) {

    public static ProjectSupplierResponse from(ProjectSupplier link) {
        Supplier supplier = link.getSupplier();
        return new ProjectSupplierResponse(supplier.getId(), supplier.getPhone(), supplier.getName(),
                link.getItems().stream().sorted().toList(), supplier.isRegistered() && supplier.getUser().hasJoined(),
                link.getCreatedAt());
    }
}
