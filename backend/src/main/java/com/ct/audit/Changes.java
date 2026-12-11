package com.ct.audit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Builds an audit detail such as {@code "name Old -> New; budget 500000 -> 650000"}: one entry per field
 * whose value differs. Numbers compare by value, so 5 and 5.00 are the same.
 */
public final class Changes {

    private final List<String> parts = new ArrayList<>();

    /** Adds "field old -> new" if the two differ ("-" stands for an empty value). */
    public Changes field(String name, Object before, Object after) {
        if (!same(before, after)) {
            parts.add(name + " " + show(before) + " -> " + show(after));
        }
        return this;
    }

    /** The detail text, or null when nothing changed. */
    public String text() {
        return parts.isEmpty() ? null : String.join("; ", parts);
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) {
            return x.compareTo(y) == 0;
        }
        return Objects.equals(a, b);
    }

    private static String show(Object value) {
        if (value == null) {
            return "-";
        }
        return value instanceof BigDecimal d ? d.stripTrailingZeros().toPlainString() : value.toString();
    }
}
