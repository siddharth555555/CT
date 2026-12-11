package com.ct.report;

import com.ct.common.Dates;
import com.ct.report.dto.AlertResponse;
import com.ct.report.dto.SummaryResponse;
import jakarta.validation.constraints.Positive;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Mismatch alerts (roadmap F23) and the daily owner summary (F24), shown in the app for now. */
@RestController
@RequestMapping("/projects/{projectId}")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/alerts")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<AlertResponse> alerts(@PathVariable @Positive Long projectId) {
        return reportService.alerts(projectId);
    }

    /** One day on site; {@code date} defaults to today (India). */
    @GetMapping("/summary")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public SummaryResponse summary(@PathVariable @Positive Long projectId,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                   LocalDate date) {
        return reportService.summary(projectId, date == null ? Dates.today() : date);
    }
}
