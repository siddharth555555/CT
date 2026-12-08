package com.ct.supplier.dto;

import java.util.List;

/**
 * The logged-in supplier's own view.
 *
 * @param items    everything they supply, merged across all their projects, sorted
 * @param projects projects they supply to (id and name only)
 */
public record MySupplierResponse(Long supplierId, String phone, String name, List<String> items,
                                 List<SuppliedProject> projects) {

    public record SuppliedProject(Long id, String name) {
    }
}
