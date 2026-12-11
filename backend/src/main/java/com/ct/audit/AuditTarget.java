package com.ct.audit;

/** What kind of record an audit event is about; with the target id it points at one row. */
public enum AuditTarget {
    PROJECT,
    MEMBER,
    SUPPLIER,
    STAGE,
    MILESTONE,
    AGREEMENT,
    ORDER,
    ORDER_LINE,
    DELIVERY,
    PAYMENT,
    ATTACHMENT,
    DAILY_LOG
}
