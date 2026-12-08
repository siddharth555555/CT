package com.ct.project;

/** How the contractor is engaged. Decides who buys material (later: bills, stock ledger). */
public enum ContractType {
    /** Contractor supplies labour; the owner buys material. */
    LABOUR_ONLY,
    /** Contractor supplies labour and material. */
    LABOUR_MATERIAL,
    /** Contractor delivers the finished job for a fixed price. */
    TURNKEY
}
