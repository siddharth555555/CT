package com.ct.account.dto;

import java.util.List;

/**
 * The supplier's own view of what each site owes them.
 *
 * @param waiting payments sites recorded that the supplier hasn't answered yet
 */
public record SupplierTally(DealerTotals totals, List<Site> sites, int waiting) {

    public record Site(Long projectId, String projectName, int orders, DealerTotals totals) {
    }
}
