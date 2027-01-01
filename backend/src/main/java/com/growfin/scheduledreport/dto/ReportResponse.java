package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.ReportType;

import java.time.Instant;
import java.util.List;

public record ReportResponse(
        Long id,
        String name,
        ReportType type,
        ReportParamsDto params,
        ReportCadence cadence,
        List<String> days,
        Integer dayOfMonth,
        String runTime,
        String timezone,
        DeliveryType delivery,
        ReportFormat format,
        List<String> recipients,
        boolean active,
        Instant nextRunAt,
        String ownerId,
        int templateVersion,
        LastRunSummaryDto lastRun,
        Instant createdAt,
        Instant updatedAt
) {}
