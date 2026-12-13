package com.ct.notify;

/** What an in-app alert is about. The frontend picks an icon from it. */
public enum NotificationType {
    ORDER_PLACED,
    ORDER_ACCEPTED,
    ORDER_REJECTED,
    ORDER_DATE_CHANGED,
    DELIVERY_DISPUTED,
    PAYMENT_RECORDED,
    PAYMENT_CONFIRMED,
    PAYMENT_NOT_RECEIVED,
    RECEIPT_RECORDED,
    RECEIPT_DECIDED,
    REVIEW_ADDED,
    PAGE_HIDDEN
}
