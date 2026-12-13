package com.ct.supplier.dto;

import com.ct.supplier.CatalogItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/** @param rateUpdatedAt when the item last changed: how fresh the rate is */
public record CatalogItemResponse(Long id, String category, String categoryLabel, String name, String unit,
                                  BigDecimal rate, BigDecimal minQty, String deliveryNote, Integer leadTimeDays,
                                  Instant rateUpdatedAt) {

    public static CatalogItemResponse from(CatalogItem item, Map<String, String> labels) {
        return new CatalogItemResponse(item.getId(), item.getCategory(),
                labels.getOrDefault(item.getCategory(), item.getCategory()), item.getName(), item.getUnit(),
                item.getRate(), item.getMinQty(), item.getDeliveryNote(), item.getLeadTimeDays(),
                item.getUpdatedAt());
    }
}
