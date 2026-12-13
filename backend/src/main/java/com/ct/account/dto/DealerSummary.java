package com.ct.account.dto;

import java.util.List;

/** One dealer in the buyer's "Dealers" list, totals over the caller's own money on every site. */
public record DealerSummary(Long supplierId, String name, String phone, int orders, List<String> sites,
                            DealerTotals totals) {
}
