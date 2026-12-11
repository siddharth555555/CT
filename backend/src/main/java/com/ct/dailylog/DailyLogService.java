package com.ct.dailylog;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.Changes;
import com.ct.attachment.AttachmentRepository;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.dailylog.dto.DailyLogRequest;
import com.ct.dailylog.dto.DailyLogResponse;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.project.ProjectStatus;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The contractor's "used today" log (roadmap F18). Usage feeds stock (delivered minus used), the
 * mismatch alerts and the owner's daily summary.
 *
 * <p>Rules:
 * <ul>
 *   <li>Only while the project is ACTIVE (PROJECT_NOT_ACTIVE).</li>
 *   <li>Only today and the last {@code daily-log.edit-days} days can be saved; a future or older day
 *       is DAILY_LOG_CLOSED. The same window locks the day's photos.</li>
 *   <li>Saving replaces the whole day. Items must be in config (INVALID_SUPPLY_ITEM, INVALID_UNIT),
 *       each item and unit once (DUPLICATE_LOG_ITEM), and the day needs an item or a note
 *       (DAILY_LOG_EMPTY).</li>
 *   <li>Anyone with LOG_WORK may save any open day, so the contractor's team can share one log; the
 *       log keeps who first saved it and who saved it last.</li>
 * </ul>
 */
@Service
public class DailyLogService {

    private final DailyLogRepository logs;
    private final ProjectRepository projects;
    private final ConfigService configService;
    private final AttachmentRepository attachments;
    private final AuditLog audit;

    public DailyLogService(DailyLogRepository logs, ProjectRepository projects, ConfigService configService,
                           AttachmentRepository attachments, AuditLog audit) {
        this.audit = audit;
        this.logs = logs;
        this.projects = projects;
        this.configService = configService;
        this.attachments = attachments;
    }

    /**
     * Creates or replaces the log for a day.
     *
     * @throws ApiException PROJECT_NOT_ACTIVE, DAILY_LOG_CLOSED, INVALID_SUPPLY_ITEM, INVALID_UNIT,
     *                      DUPLICATE_LOG_ITEM or DAILY_LOG_EMPTY as described on the class
     */
    @Transactional
    public DailyLogResponse save(Long projectId, LocalDate date, DailyLogRequest request) {
        Project project = projects.getOrThrow(projectId);
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new ApiException(ErrorCode.PROJECT_NOT_ACTIVE);
        }
        requireEditable(date);
        List<UsedItem> items = normalize(request.items());
        String note = Text.trimToNull(request.note());
        if (items.isEmpty() && note == null) {
            throw new ApiException(ErrorCode.DAILY_LOG_EMPTY);
        }
        DailyLog log = logs.findByProjectIdAndLogDate(projectId, date)
                .orElseGet(() -> new DailyLog(projectId, date));
        boolean isNew = log.getId() == null;
        String before = isNew ? null : describe(log.getItems(), log.getNote());
        log.record(items, note);
        logs.saveAndFlush(log);
        audit.record(projectId, AuditTarget.DAILY_LOG, log.getId(), isNew ? AuditAction.CREATED : AuditAction.UPDATED,
                date + ": " + (isNew ? describe(items, note) : new Changes()
                        .field("log", before, describe(log.getItems(), log.getNote())).text()));
        return response(log);
    }

    /** The log for a day. @throws ApiException DAILY_LOG_NOT_FOUND if nothing was logged that day */
    @Transactional(readOnly = true)
    public DailyLogResponse get(Long projectId, LocalDate date) {
        return response(logs.getOrThrow(projectId, date));
    }

    /**
     * Filtered page, newest day first by default. Search matches the note and the items used; the
     * date range is on the log's day; {@code item} keeps days that used that item.
     */
    @Transactional(readOnly = true)
    public PageResponse<DailyLogResponse> list(Long projectId, ListParams params, String item) {
        String text = params.text();
        String itemCode = Text.trimToNull(item);
        Specification<DailyLog> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("projectId"), projectId));
            Specs.dateRange(cb, root.get("logDate"), params, where);
            if (text != null || itemCode != null) {
                Join<DailyLog, UsedItem> used = root.join("items", JoinType.LEFT);
                query.distinct(true);
                if (text != null) {
                    where.add(cb.or(Specs.contains(cb, root.get("note"), text),
                            Specs.contains(cb, used.get("item"), text)));
                }
                if (itemCode != null) {
                    where.add(cb.equal(used.get("item"), itemCode.toUpperCase(Locale.ROOT)));
                }
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<DailyLog> page = logs.findAll(spec, params.pageable("logDate"));
        List<Long> ids = page.getContent().stream().map(DailyLog::getId).toList();
        Map<Long, DailyLog> loaded = logs.findByIdIn(ids).stream()
                .collect(Collectors.toMap(DailyLog::getId, Function.identity()));
        var files = attachments.forDailyLogs(ids);
        LocalDate today = Dates.today();
        List<DailyLogResponse> items = ids.stream().map(loaded::get)
                .map(l -> DailyLogResponse.from(l, files.getOrDefault(l.getId(), List.of()), isEditable(l.getLogDate(), today)))
                .toList();
        return PageResponse.of(page, items, null);
    }

    /** The project's log for a day, if there is one (for the daily summary). */
    @Transactional(readOnly = true)
    public Optional<DailyLogResponse> find(Long projectId, LocalDate date) {
        return logs.findByProjectIdAndLogDate(projectId, date).map(this::response);
    }

    /** Item|unit key to total used so far (for stock and alerts). */
    @Transactional(readOnly = true)
    public Map<String, UsedItem> usedTotals(Long projectId) {
        return logs.usedTotals(projectId).stream().collect(Collectors.toMap(UsedItem::key, Function.identity()));
    }

    /** Whether a day can still be saved, and its photos added or removed. */
    public boolean isEditable(LocalDate date) {
        return isEditable(date, Dates.today());
    }

    /** @throws ApiException DAILY_LOG_CLOSED for a future day or one past the edit window */
    public void requireEditable(LocalDate date) {
        if (!isEditable(date)) {
            throw new ApiException(ErrorCode.DAILY_LOG_CLOSED);
        }
    }

    private boolean isEditable(LocalDate date, LocalDate today) {
        return !date.isAfter(today) && !date.isBefore(today.minusDays(configService.dailyLogEditDays()));
    }

    private List<UsedItem> normalize(List<DailyLogRequest.Item> requested) {
        if (requested == null) {
            return List.of();
        }
        Set<String> allowedItems = configService.supplyItems();
        Set<String> allowedUnits = configService.supplyUnits();
        Set<String> seen = new HashSet<>();
        List<UsedItem> items = new ArrayList<>();
        for (DailyLogRequest.Item r : requested) {
            UsedItem used = new UsedItem(Codes.require(r.item(), allowedItems, ErrorCode.INVALID_SUPPLY_ITEM),
                    Codes.require(r.unit(), allowedUnits, ErrorCode.INVALID_UNIT), r.quantity());
            if (!seen.add(used.key())) {
                throw new ApiException(ErrorCode.DUPLICATE_LOG_ITEM);
            }
            items.add(used);
        }
        return items;
    }

    private DailyLogResponse response(DailyLog log) {
        return DailyLogResponse.from(log, attachments.forDailyLogs(List.of(log.getId())).getOrDefault(log.getId(), List.of()),
                isEditable(log.getLogDate()));
    }

    /** "CEMENT 5 BAG, SAND 2 CFT; note: rain after 3pm", for the audit detail. */
    private static String describe(List<UsedItem> items, String note) {
        String used = items.stream().map(i -> i.item() + " " + i.quantity().stripTrailingZeros().toPlainString()
                + " " + i.unit()).collect(java.util.stream.Collectors.joining(", "));
        return note == null ? used : used.isEmpty() ? "note: " + note : used + "; note: " + note;
    }
}
