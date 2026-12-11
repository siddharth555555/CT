package com.ct.rbac;

/**
 * Actions that code checks for. Roles are mapped to these in the app_config table.
 */
public enum Permission {
    VIEW_PROJECT,
    EDIT_PROJECT,
    START_PROJECT,
    UPDATE_STAGE,
    PROPOSE_TERMS,
    MANAGE_MEMBERS,
    MANAGE_SUPPLIERS,
    APPROVE_MILESTONE,
    VIEW_PAYMENTS,
    LOG_WORK,
    REQUEST_MILESTONE,
    VIEW_ORDERS,
    PLACE_ORDER,
    RESPOND_ORDER,
    RECORD_DELIVERY,
    RECORD_PAYMENT,
    CONFIRM_DELIVERY,
    UPLOAD_DOCUMENTS,
    SIGN_OFF,
    VIEW_HISTORY
}
