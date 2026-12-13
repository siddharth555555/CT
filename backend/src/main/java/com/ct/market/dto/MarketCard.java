package com.ct.market.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One supplier in search results.
 *
 * @param deliversHere  whether they deliver to the chosen site's pincode or city; null when no site was chosen
 * @param priceFrom     lowest rate among the matching items, and its unit; null if all are "ask for rate"
 * @param rateUpdatedAt when the newest matching item changed
 * @param onMySites     already added to one of the caller's sites
 */
public record MarketCard(Long id, String businessName, String city, List<String> categories,
                         BigDecimal priceFrom, String priceUnit, String priceItem, BigDecimal rating, int reviewCount,
                         Integer leadTimeDays, Boolean deliversHere, Instant rateUpdatedAt, boolean onMySites) {
}
