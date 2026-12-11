package com.ct.order;

/**
 * Whose money pays for an order's material. Only that side sees the order's rates, bill amounts, bill
 * files and payments, and only that side records payments against it.
 */
public enum Buyer {
    /** The owner buys: labour-only jobs, or anything the owner orders himself. */
    OWNER,
    /** The contractor buys from his own dealers: labour + material and turnkey jobs. */
    CONTRACTOR
}
