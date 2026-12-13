package com.ct.supplier.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The supplier's own page. Pincodes are where they deliver; {@code citywide} adds all of {@code city}.
 *
 * @param leadTimeDays typical days from accepting an order to delivery (0 = same day)
 */
public record SupplierProfileRequest(
        @NotBlank @Size(max = 120) String businessName,
        @Size(max = 80) String city,
        @Size(max = 500) String about,
        @Size(max = 20) String gstNo,
        @Min(0) @Max(60) Integer leadTimeDays,
        @Size(max = 120) String minOrderText,
        @Size(max = 120) String deliveryChargeText,
        boolean citywide,
        @Size(max = 50) List<@Pattern(regexp = "[1-9]\\d{5}", message = "must be a 6 digit pincode") String> pincodes) {
}
