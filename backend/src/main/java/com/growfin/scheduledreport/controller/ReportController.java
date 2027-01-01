package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.dto.*;
import com.growfin.scheduledreport.security.AuthUserPrincipal;
import com.growfin.scheduledreport.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ReportResponse>> listReports(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(reportService.listReports(page, size));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<ReportResponse> createReport(
            @Valid @RequestBody ReportRequest request,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        String owner = principal == null ? "system" : principal.username();
        ReportResponse created = reportService.createReport(request, owner);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReportResponse> getReport(@PathVariable Long id) {
        return ResponseEntity.ok(reportService.getReport(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<ReportResponse> updateReport(
            @PathVariable Long id,
            @Valid @RequestBody ReportRequest request
    ) {
        return ResponseEntity.ok(reportService.updateReport(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<Void> deleteReport(@PathVariable Long id) {
        reportService.deleteReport(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/next-runs")
    public ResponseEntity<List<NextRunOccurrenceDto>> getNextRuns(@PathVariable Long id) {
        return ResponseEntity.ok(reportService.getNextRuns(id, 5));
    }

    @PostMapping("/preview-next-runs")
    public ResponseEntity<List<NextRunOccurrenceDto>> previewNextRuns(
            @Valid @RequestBody SchedulePreviewRequest request
    ) {
        return ResponseEntity.ok(reportService.previewNextRuns(request, 5));
    }

    @PostMapping("/{id}/run")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<ReportRunResponse> runNow(@PathVariable Long id) {
        ReportRunResponse run = reportService.triggerManualRun(id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(run);
    }
}
