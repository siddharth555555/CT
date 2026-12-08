package com.ct.order;

/** PLACED -> ACCEPTED -> PARTLY_DELIVERED -> DELIVERED; or REJECTED (by supplier) / CANCELLED (by buyer). */
public enum OrderStatus {
    PLACED,
    ACCEPTED,
    PARTLY_DELIVERED,
    DELIVERED,
    REJECTED,
    CANCELLED
}
