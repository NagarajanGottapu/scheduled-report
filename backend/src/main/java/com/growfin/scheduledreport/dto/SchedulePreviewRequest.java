package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.ReportCadence;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SchedulePreviewRequest(
        @NotNull(message = "Cadence is required")
        ReportCadence cadence,
        List<String> days,
        Integer dayOfMonth,
        @NotBlank(message = "Run time is required in HH:mm format")
        String runTime,
        String timezone
) {}
