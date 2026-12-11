package com.ct.common;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * Query parameters every list endpoint takes: free-text search, a date range (both ends included,
 * India dates), newest/oldest order and paging. Each endpoint says which date the range filters on.
 *
 * <p>Example: {@code ?q=cement&from=2026-12-01&to=2026-12-31&sort=oldest&page=0&size=20}.
 */
public record ListParams(
        @Size(max = 100) String q,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @Pattern(regexp = "newest|oldest", message = "must be newest or oldest") String sort,
        @Min(0) Integer page,
        @Min(1) @Max(200) Integer size) {

    public static final int DEFAULT_SIZE = 20;

    /** The trimmed search text, or null when there is none. */
    public String text() {
        return Text.trimToNull(q);
    }

    /**
     * The page to load, sorted by the given properties (newest first unless sort=oldest).
     *
     * @throws ApiException INVALID_DATE_RANGE if {@code to} is before {@code from}
     */
    public Pageable pageable(String... sortBy) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
        Sort.Direction direction = "oldest".equals(sort) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(page == null ? 0 : page, size == null ? DEFAULT_SIZE : size, Sort.by(direction, sortBy));
    }
}
