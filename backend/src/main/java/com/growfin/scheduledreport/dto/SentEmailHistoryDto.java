package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.RunTrigger;

import java.time.Instant;
import java.util.List;

public record SentEmailHistoryDto(
        Long runId,
        Long reportId,
        String reportName,
        ReportFormat format,
        RunTrigger trigger,
        List<String> recipients,
        Integer rowCount,
        boolean downloadable,
        Instant emailSentAt
) {}
