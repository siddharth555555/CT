package com.ct.order.dto;

import java.time.LocalDate;

/** Optional body when accepting: a new expected delivery date (the site is told if it changes). */
public record AcceptOrderRequest(LocalDate expectedOn) {
}
