package com.ct.payment;

import com.ct.milestone.Milestone;
import com.ct.order.Buyer;
import com.ct.order.PurchaseOrder;
import com.ct.project.ContractType;
import com.ct.project.Project;
import com.ct.rbac.Permission;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.security.CurrentUser;
import org.springframework.stereotype.Component;

/**
 * Who handles which money on a project. There are two sides: the OWNER side (whoever holds
 * VIEW_PAYMENTS) and the CONTRACTOR side (a contractor member).
 *
 * <ul>
 *   <li>An order belongs to the side that buys it ({@link Buyer}): only that side, and the order's own
 *       supplier, see its money, and only that side pays it.</li>
 *   <li>Rates, bill amounts and bill files of an owner-bought order stay visible to every member, as
 *       before; those of a contractor-bought order only to the contractor side and the supplier.</li>
 *   <li>Payment terms (milestones) are the owner's to pay; their payee may also record what he received.</li>
 * </ul>
 */
@Component
public class MoneyAccess {

    private final ProjectAccess access;

    public MoneyAccess(ProjectAccess access) {
        this.access = access;
    }

    /** The caller's money side on a project, or null if they handle no money there. */
    public Buyer side(Long projectId) {
        if (access.has(projectId, Permission.VIEW_PAYMENTS)) {
            return Buyer.OWNER;
        }
        return access.roleOf(projectId) == Role.CONTRACTOR ? Buyer.CONTRACTOR : null;
    }

    /**
     * Who buys a new order placed (or a truck logged) by the caller: the contractor's side on a job where
     * he supplies the material, unless the caller is on the owner side; otherwise the owner.
     */
    public Buyer buyerOfNewOrder(Project project) {
        ContractType contract = project.getContractType();
        boolean contractorJob = contract != null && contract.contractorBuysMaterial();
        return contractorJob && side(project.getId()) != Buyer.OWNER ? Buyer.CONTRACTOR : Buyer.OWNER;
    }

    /** May see the order's total, paid and balance, and its payments. */
    public boolean seesMoney(Long projectId, PurchaseOrder order) {
        return isOwnSupplier(order) || side(projectId) == order.getBoughtBy();
    }

    /** May see the order's rates, bill amounts and bill files. */
    public boolean seesRates(Long projectId, PurchaseOrder order) {
        return order.getBoughtBy() == Buyer.OWNER || seesMoney(projectId, order);
    }

    /** May record a payment against the order. */
    public boolean pays(Long projectId, PurchaseOrder order) {
        return side(projectId) == order.getBoughtBy();
    }

    /** May record a payment against payment terms: the owner side, or the payee for what he received. */
    public boolean handles(Long projectId, Milestone milestone) {
        return side(projectId) == Buyer.OWNER || isPayee(milestone);
    }

    /** May see a payment in the ledger. */
    public boolean sees(Long projectId, Payment payment) {
        return payment.getOrder() != null
                ? side(projectId) == payment.getOrder().getBoughtBy()
                : handles(projectId, payment.getMilestone());
    }

    private static boolean isPayee(Milestone milestone) {
        return milestone.getPayee() != null && milestone.getPayee().getId().equals(CurrentUser.id());
    }

    /** The caller is the order's own supplier. */
    public static boolean isOwnSupplier(PurchaseOrder order) {
        return order.getSupplier().getUser() != null
                && order.getSupplier().getUser().getId().equals(CurrentUser.id());
    }
}
