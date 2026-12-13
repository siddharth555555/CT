package com.ct.account.dto;

import java.time.Instant;
import java.util.List;

/**
 * A read-only account statement anyone with the link may open until it expires. It shows the dealer's
 * name, each site's name, the orders and payments; no phone numbers or addresses.
 */
public record StatementResponse(String dealerName, Instant madeAt, Instant expiresAt, DealerTotals totals,
                                List<DealerOrderRow> orders) {
}
