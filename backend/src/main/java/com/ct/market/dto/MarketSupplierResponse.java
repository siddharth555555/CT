package com.ct.market.dto;

import com.ct.supplier.dto.CatalogItemResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A supplier's public page as an owner or contractor sees it.
 *
 * @param phone    only when the supplier is already on one of the caller's sites, else null
 * @param sites    the caller's sites they may add suppliers to, and whether this supplier is on each
 */
public record MarketSupplierResponse(Long id, String businessName, String city, String about, String gstNo,
                                     Integer leadTimeDays, String minOrderText, String deliveryChargeText,
                                     boolean citywide, List<String> pincodes, String phone,
                                     List<CatalogItemResponse> items, BigDecimal rating, int reviewCount,
                                     List<Review> reviews, List<Site> sites) {

    public record Review(int rating, String comment, String reply, Instant at) {
    }

    /** @param deliversHere null when the site has no pincode or city in its details */
    public record Site(Long id, String name, boolean added, Boolean deliversHere) {
    }
}
