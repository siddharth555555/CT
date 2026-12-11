package com.ct.order;

/**
 * A truck: RECORDED (entered) -> CONFIRMED or DISPUTED (checked on site); a correction goes back to RECORDED.
 * PENDING only describes an order line with no trucks yet.
 */
public enum DeliveryStatus {
    PENDING,
    RECORDED,
    CONFIRMED,
    DISPUTED
}
