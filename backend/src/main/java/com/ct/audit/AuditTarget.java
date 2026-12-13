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
    DAILY_LOG,
    /** A supplier's own page; also admin hides and user reports (no project). */
    SUPPLIER_PAGE,
    CATALOG_ITEM,
    /** A category in config supply.items (target id 0). */
    CATEGORY,
    RECEIPT,
    REVIEW,
    STATEMENT
}
