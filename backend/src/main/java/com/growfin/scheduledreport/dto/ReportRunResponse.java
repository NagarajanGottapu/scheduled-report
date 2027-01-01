package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.entity.RunTrigger;

import java.time.Instant;

public record ReportRunResponse(
        Long id,
        Long reportId,
        String reportName,
        ReportType reportType,
        RunTrigger trigger,
        Instant scheduledFor,
        RunStatus status,
        Integer rowCount,
        String fileKey,
        boolean downloadable,
        String lastError,
        int attemptCount,
        int maxAttempts,
        String paramsSnapshot,
        int templateVersion,
        DeliveryType delivery,
        ReportFormat format,
        String timezone,
        boolean inDlq,
        String dlqReason,
        Long replayedFromRunId,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt
) {}
