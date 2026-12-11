package com.ct.stage;

/** NOT_STARTED -> IN_PROGRESS -> DONE. SKIPPED = taken out of this site's plan; can be restored to NOT_STARTED. */
public enum StageStatus {
    NOT_STARTED,
    IN_PROGRESS,
    DONE,
    SKIPPED
}
