package com.ct.stage;

/**
 * Where a new site's stage plan comes from: the standard plan for its type, one of the creator's saved
 * templates, a copy of another of their sites, or just Handover (the rest added by hand).
 */
public enum PlanSource {
    STANDARD,
    TEMPLATE,
    SITE,
    EMPTY
}
