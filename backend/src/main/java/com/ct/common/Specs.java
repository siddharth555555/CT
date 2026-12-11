package com.ct.common;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Small helpers for building list filters with the JPA Criteria API, so every list searches and
 * filters dates the same way.
 */
public final class Specs {

    private Specs() {
    }

    /** Case-insensitive "contains" match. The text's own % and _ are matched literally. */
    public static Predicate contains(CriteriaBuilder cb, Expression<String> field, String text) {
        String escaped = text.toUpperCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return cb.like(cb.upper(field), "%" + escaped + "%", '\\');
    }

    /** Adds from/to limits on a date column (both ends included). */
    public static void dateRange(CriteriaBuilder cb, Expression<LocalDate> field, ListParams params,
                                 List<Predicate> where) {
        if (params.from() != null) {
            where.add(cb.greaterThanOrEqualTo(field, params.from()));
        }
        if (params.to() != null) {
            where.add(cb.lessThanOrEqualTo(field, params.to()));
        }
    }

    /** Adds from/to limits on a timestamp column, using whole India days (both ends included). */
    public static void instantRange(CriteriaBuilder cb, Expression<Instant> field, ListParams params,
                                    List<Predicate> where) {
        if (params.from() != null) {
            where.add(cb.greaterThanOrEqualTo(field, params.from().atStartOfDay(Dates.INDIA).toInstant()));
        }
        if (params.to() != null) {
            where.add(cb.lessThan(field, params.to().plusDays(1).atStartOfDay(Dates.INDIA).toInstant()));
        }
    }

    /** The search text as an id when it is a number like "14" or "#14", else null. */
    public static Long asId(String text) {
        String digits = text.startsWith("#") ? text.substring(1) : text;
        return digits.matches("\\d{1,18}") ? Long.valueOf(digits) : null;
    }
}
