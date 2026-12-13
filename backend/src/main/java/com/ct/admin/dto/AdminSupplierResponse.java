package com.ct.admin.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** A supplier page as CT admin sees it. {@code reports} counts "report this page" taps. */
public record AdminSupplierResponse(Long id, String businessName, String phone, String city, boolean listed,
                                    boolean hidden, String hiddenReason, int items, BigDecimal rating,
                                    int reviewCount, long reports, Instant listedAt) {
}
