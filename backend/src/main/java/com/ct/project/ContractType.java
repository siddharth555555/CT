package com.ct.project;

/** How the contractor is engaged. Decides who buys material, so whose orders and dealer rates they are. */
public enum ContractType {
    /** Contractor supplies labour; the owner buys material. */
    LABOUR_ONLY,
    /** Contractor supplies labour and material. */
    LABOUR_MATERIAL,
    /** Contractor delivers the finished job for a fixed price. */
    TURNKEY;

    /** The contractor buys the material, so orders from his side are his own money. */
    public boolean contractorBuysMaterial() {
        return this != LABOUR_ONLY;
    }
}
