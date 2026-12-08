package com.ct.rbac;

/**
 * Actions that code checks for. Roles are mapped to these in the app_config table.
 */
public enum Permission {
    VIEW_PROJECT,
    EDIT_PROJECT,
    MANAGE_MEMBERS,
    MANAGE_SUPPLIERS,
    APPROVE_MILESTONE,
    VIEW_PAYMENTS,
    LOG_WORK,
    REQUEST_MILESTONE,
    RECORD_DELIVERY,
    CONFIRM_DELIVERY,
    UPLOAD_DRAWINGS,
    SIGN_OFF
}
