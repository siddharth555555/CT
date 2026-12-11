package com.ct.audit.dto;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditEvent;
import com.ct.audit.AuditTarget;
import com.ct.user.AppUser;
import java.time.Instant;

/**
 * One history entry.
 *
 * @param byName the person's name, or their phone if they have no name; null for system changes
 */
public record AuditEventResponse(Long id, AuditTarget target, Long targetId, AuditAction action, String detail,
                                 Long byUserId, String byName, Instant at) {

    public static AuditEventResponse from(AuditEvent e, AppUser by) {
        return new AuditEventResponse(e.getId(), e.getTarget(), e.getTargetId(), e.getAction(), e.getDetail(),
                e.getCreatedBy(), by == null ? null : by.getName() != null ? by.getName() : by.getPhone(),
                e.getCreatedAt());
    }
}
