package com.ct.audit;

import com.ct.audit.dto.AuditEventResponse;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The project's history of changes (roadmap F05); VIEW_HISTORY (the owner by default). */
@RestController
@RequestMapping("/projects/{projectId}/history")
public class AuditController {

    private final AuditLog auditLog;

    public AuditController(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    /**
     * Newest first. {@code target} takes several kinds (comma-separated), {@code targetId} one record's
     * entries; the date range is on when the change was made.
     */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_HISTORY')")
    public PageResponse<AuditEventResponse> list(@PathVariable @Positive Long projectId,
                                                 @Valid @ModelAttribute ListParams params,
                                                 @RequestParam(required = false) List<AuditTarget> target,
                                                 @RequestParam(required = false) @Positive Long targetId) {
        return auditLog.list(projectId, params, target, targetId);
    }
}
