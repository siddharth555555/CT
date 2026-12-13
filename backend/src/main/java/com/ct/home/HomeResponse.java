package com.ct.home;

import com.ct.order.Buyer;
import com.ct.rbac.Role;

import java.math.BigDecimal;
import java.util.List;

/**
 * What the first screen after login shows, per role. One user can be several things (an owner on one site,
 * a contractor on another, and a supplier); the app shows each part they have.
 *
 * @param admin      CT admin (categories, reported pages, history)
 * @param market     may browse suppliers (owners and contractors, or someone with no site and no supplier page)
 * @param supplier   the supplier part, or null if they aren't a supplier
 * @param sites      sites they are a member of (not those they only supply)
 */
public record HomeResponse(String name, boolean admin, boolean market, long unread, List<SiteCard> sites,
                           SupplierPart supplier) {

    /**
     * @param side     whose money the caller handles there; null for site team (no money shown)
     * @param paid     confirmed payments of the caller's side (orders and, for the owner, payment terms)
     * @param pending  order payments recorded by the caller's side that the dealer hasn't confirmed
     * @param due      delivered value of the side's orders not yet paid (confirmed)
     */
    public record SiteCard(Long id, String name, Role role, Buyer side, String status, int openOrders,
                           int lateOrders, BigDecimal paid, BigDecimal pending, BigDecimal due, int receiptsWaiting,
                           int notReceived) {
    }

    /**
     * @param listed       their page is published (and not hidden)
     * @param hiddenReason set when CT admin hid their page
     * @param newOrders    orders waiting for accept / reject
     * @param toDeliver    accepted, not fully delivered
     * @param toConfirm    payments sites recorded that wait for their answer
     */
    public record SupplierPart(Long id, String businessName, boolean listed, String hiddenReason, int newOrders,
                               int toDeliver, int toConfirm, BigDecimal due) {
    }
}
