package com.ct.attachment;

/**
 * Who sees a vault document. Suppliers never see the vault (it needs VIEW_PROJECT).
 */
public enum DocumentVisibility {
    /** Every member of the site. */
    EVERYONE,
    /** Only the person who uploaded it, e.g. a contractor's own dealer bills; not even the owner. */
    ONLY_ME
}
