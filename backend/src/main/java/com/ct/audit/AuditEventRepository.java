package com.ct.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/** Append-only: services add rows through {@link AuditLog}; nothing updates or deletes them. */
public interface AuditEventRepository extends JpaRepository<AuditEvent, Long>, JpaSpecificationExecutor<AuditEvent> {

    /** How many times each target was reported: rows of [targetId, count]. */
    @Query("select e.targetId, count(e) from AuditEvent e where e.projectId is null and e.target = :target"
            + " and e.action = :action group by e.targetId")
    List<Object[]> countByTarget(AuditTarget target, AuditAction action);
}
