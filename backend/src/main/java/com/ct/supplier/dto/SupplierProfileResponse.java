package com.ct.supplier.dto;

import com.ct.review.Ratings;
import com.ct.supplier.Supplier;

import java.math.BigDecimal;
import java.util.List;

/**
 * The supplier's own page as they edit it.
 *
 * @param listed       published by the supplier
 * @param hidden       hidden by CT admin (then {@code hiddenReason} says why); not shown in search even if listed
 * @param missing      what's still needed before the page can be published (empty when ready)
 */
public record SupplierProfileResponse(Long id, String phone, String businessName, String city, String about,
                                      String gstNo, Integer leadTimeDays, String minOrderText,
                                      String deliveryChargeText, boolean citywide, List<String> pincodes,
                                      boolean listed, boolean hidden, String hiddenReason,
                                      List<CatalogItemResponse> items, BigDecimal rating, int reviewCount,
                                      List<String> missing) {

    public static SupplierProfileResponse from(Supplier s, List<CatalogItemResponse> items, Ratings ratings,
                                               List<String> missing) {
        return new SupplierProfileResponse(s.getId(), s.getPhone(), s.getBusinessName(), s.getCity(), s.getAbout(),
                s.getGstNo(), s.getLeadTimeDays(), s.getMinOrderText(), s.getDeliveryChargeText(), s.isCitywide(),
                List.copyOf(s.getPincodes()), s.getListedAt() != null, s.getHiddenAt() != null, s.getHiddenReason(),
                items, ratings.average(), ratings.count(), missing);
    }
}
