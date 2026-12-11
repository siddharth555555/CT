package com.ct.audit;

import com.ct.audit.dto.AuditEventResponse;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A project's history (roadmap F05). Every service that changes project data calls {@link #record} in the
 * same transaction as the change, so an entry exists exactly when the change was saved. Entries are never
 * edited or removed.
 */
@Service
public class AuditLog {

    private final AuditEventRepository events;
    private final AppUserRepository users;

    public AuditLog(AuditEventRepository events, AppUserRepository users) {
        this.events = events;
        this.users = users;
    }

    /**
     * Adds an entry, as the logged-in user. Must run inside the caller's write transaction.
     *
     * @param detail short plain text such as "quantity 50 -> 45", or null
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long projectId, AuditTarget target, Long targetId, AuditAction action, String detail) {
        String text = detail == null || detail.isBlank() ? null
                : detail.length() > 500 ? detail.substring(0, 500) : detail;
        events.save(new AuditEvent(projectId, target, targetId, action, text));
    }

    /** Same as {@link #record(Long, AuditTarget, Long, AuditAction, String)} with no detail. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long projectId, AuditTarget target, Long targetId, AuditAction action) {
        record(projectId, target, targetId, action, null);
    }

    /**
     * Filtered page, newest first by default. Search matches the detail text, or a target id like "14";
     * the date range is on when it happened; {@code targets} keeps only those kinds of record.
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> list(Long projectId, ListParams params, List<AuditTarget> targets,
                                                 Long targetId) {
        String text = params.text();
        Specification<AuditEvent> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("projectId"), projectId));
            if (targets != null && !targets.isEmpty()) {
                where.add(root.get("target").in(targets));
            }
            if (targetId != null) {
                where.add(cb.equal(root.get("targetId"), targetId));
            }
            if (text != null) {
                Long id = Specs.asId(text);
                where.add(id != null
                        ? cb.or(cb.equal(root.get("targetId"), id), Specs.contains(cb, root.get("detail"), text))
                        : Specs.contains(cb, root.get("detail"), text));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<AuditEvent> page = events.findAll(spec, params.pageable("createdAt", "id"));
        Map<Long, AppUser> by = users.findAllById(page.getContent().stream().map(AuditEvent::getCreatedBy)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return PageResponse.of(page, e -> AuditEventResponse.from(e, by.get(e.getCreatedBy())));
    }
}
