package com.ct.rbac;

/**
 * A person's role on one project. What each role may do is set in the app_config table
 * (rows named rbac.role.&lt;ROLE&gt;), not in code.
 */
public enum Role {
    OWNER,
    VIEWER,
    CONTRACTOR,
    DEALER,
    ARCHITECT,
    ENGINEER,
    SUPERVISOR
}
