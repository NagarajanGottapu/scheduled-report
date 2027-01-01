package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.dto.PagedResponse;
import com.growfin.scheduledreport.dto.ReportRunResponse;
import com.growfin.scheduledreport.service.DlqService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/dlq")
public class DlqController {

    private final DlqService dlqService;

    public DlqController(DlqService dlqService) {
        this.dlqService = dlqService;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ReportRunResponse>> listDlq(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(dlqService.listDlqRuns(page, size));
    }

    @PostMapping("/{runId}/replay")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ReportRunResponse> replay(@PathVariable Long runId) {
        ReportRunResponse replayed = dlqService.replay(runId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(replayed);
    }
}
