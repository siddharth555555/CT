package com.ct.common;

import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

/**
 * One page of a filtered list: the rows, how many rows match in all, and the page asked for.
 * {@code sum} is the total amount over every matching row (not just this page) on money lists,
 * so the client can show "₹X in this range"; it is null on other lists.
 */
public record PageResponse<T>(List<T> items, long total, int page, int size, BigDecimal sum) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return of(page, page.getContent().stream().map(mapper).toList(), null);
    }

    /** For pages whose rows were mapped separately (e.g. loaded again with their children). */
    public static <E, T> PageResponse<T> of(Page<E> page, List<T> items, BigDecimal sum) {
        return new PageResponse<>(items, page.getTotalElements(), page.getNumber(), page.getSize(), sum);
    }
}
