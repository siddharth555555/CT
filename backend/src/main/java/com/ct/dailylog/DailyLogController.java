package com.ct.dailylog;

import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.dailylog.dto.DailyLogRequest;
import com.ct.dailylog.dto.DailyLogResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * The site's daily "used today" log (roadmap F18). Days are India dates, e.g. {@code 2026-12-11}.
 * The day's photos are added at {@code POST /projects/{projectId}/daily-logs/{date}/attachments}.
 */
@RestController
@RequestMapping("/projects/{projectId}/daily-logs")
public class DailyLogController {

    private final DailyLogService dailyLogService;

    public DailyLogController(DailyLogService dailyLogService) {
        this.dailyLogService = dailyLogService;
    }

    /** Creates or replaces the day's log (the whole day is sent each time). */
    @PutMapping("/{date}")
    @PreAuthorize("@access.can(#projectId, 'LOG_WORK')")
    public DailyLogResponse save(@PathVariable @Positive Long projectId,
                                 @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                 @Valid @RequestBody DailyLogRequest request) {
        return dailyLogService.save(projectId, date, request);
    }

    @GetMapping("/{date}")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public DailyLogResponse get(@PathVariable @Positive Long projectId,
                                @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return dailyLogService.get(projectId, date);
    }

    /** Past days, newest first; {@code from}/{@code to} filter on the day, {@code item} on an item used. */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public PageResponse<DailyLogResponse> list(@PathVariable @Positive Long projectId, @Valid @ModelAttribute ListParams params,
                                               @RequestParam(required = false) @Size(max = 40) String item) {
        return dailyLogService.list(projectId, params, item);
    }
}
