package com.ct.account.dto;

import java.util.List;

/** A dealer's account for the caller: every order on the caller's sites, oldest first, with totals. */
public record DealerAccountResponse(Long supplierId, String name, String phone, DealerTotals totals,
                                    List<DealerOrderRow> orders) {
}
