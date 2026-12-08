package com.ct.order;

/** Per order line: PENDING -> RECORDED (delivery entered) -> CONFIRMED or DISPUTED (checked on site). */
public enum DeliveryStatus {
    PENDING,
    RECORDED,
    CONFIRMED,
    DISPUTED
}
