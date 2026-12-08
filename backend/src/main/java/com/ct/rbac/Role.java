package com.ct.rbac;

/**
 * A person's role on one project. What each role may do is set in the app_config table
 * (rows named rbac.role.&lt;ROLE&gt;), not in code.
 *
 * <p>{@link #SUPPLIER} is special: suppliers are linked through {@code project_supplier}, never added
 * as members, and they don't get project details.
 */
public enum Role {
    OWNER,
    VIEWER,
    CONTRACTOR,
    ARCHITECT,
    ENGINEER,
    SUPERVISOR,
    /** Dealer / agent / dalal who supplies material. Not a project member. */
    SUPPLIER
}
