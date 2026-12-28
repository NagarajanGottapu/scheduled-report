package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.dto.PagedResponse;
import com.growfin.scheduledreport.dto.ReportRunResponse;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.entity.RunTrigger;
import com.growfin.scheduledreport.service.RunHistoryService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final RunHistoryService runHistoryService;

    public RunController(RunHistoryService runHistoryService) {
        this.runHistoryService = runHistoryService;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ReportRunResponse>> listRuns(
            @RequestParam(required = false) Long reportId,
            @RequestParam(required = false) RunTrigger trigger,
            @RequestParam(required = false) RunStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(runHistoryService.listRuns(reportId, trigger, status, from, to, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReportRunResponse> getRun(@PathVariable Long id) {
        return ResponseEntity.ok(runHistoryService.getRun(id));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<InputStreamResource> downloadRun(@PathVariable Long id) {
        RunHistoryService.DownloadArtifact artifact = runHistoryService.openDownload(id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(artifact.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(new InputStreamResource(artifact.stream()));
    }
}
