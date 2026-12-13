package com.ct.account.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * A supplier's sales through CT orders only (opening balances left out), grouped one way.
 *
 * @param quiet categories that sold in the 90 days before the last 30, but not in the last 30
 */
public record SalesResponse(String groupBy, List<Row> rows, BigDecimal total, List<String> quiet) {

    /** @param key category code, item name, site name or month (2026-12) */
    public record Row(String key, String label, int orders, BigDecimal ordered, BigDecimal delivered) {
    }
}
