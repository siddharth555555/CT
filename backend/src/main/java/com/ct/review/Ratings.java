package com.ct.review;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Average stars and count per supplier.
 *
 * @param average one decimal, null with no reviews
 */
public record Ratings(BigDecimal average, int count) {

    public static final Ratings NONE = new Ratings(null, 0);

    public static Ratings of(List<SupplierReview> reviews) {
        if (reviews.isEmpty()) {
            return NONE;
        }
        int sum = reviews.stream().mapToInt(SupplierReview::getRating).sum();
        return new Ratings(BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(reviews.size()), 1,
                RoundingMode.HALF_UP), reviews.size());
    }

    /** Groups reviews by supplier id. */
    public static Map<Long, Ratings> bySupplier(Collection<SupplierReview> reviews) {
        Map<Long, List<SupplierReview>> grouped = new HashMap<>();
        reviews.forEach(r -> grouped.computeIfAbsent(r.getSupplier().getId(), k -> new java.util.ArrayList<>()).add(r));
        Map<Long, Ratings> out = new HashMap<>();
        grouped.forEach((id, list) -> out.put(id, of(list)));
        return out;
    }
}
