package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.entity.RunTrigger;

import java.time.Instant;

public record LastRunSummaryDto(
        Long runId,
        RunStatus status,
        RunTrigger trigger,
        Integer rowCount,
        String lastError,
        Instant finishedAt,
        Instant createdAt
) {}
