package com.growfin.scheduledreport.dto;

import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.ReportType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ReportRequest(
        @NotBlank(message = "Report name is required")
        @Size(max = 150, message = "Report name must be 150 characters or fewer")
        String name,

        @NotNull(message = "Report type is required")
        ReportType type,

        ReportParamsDto params,

        @NotNull(message = "Cadence is required")
        ReportCadence cadence,

        List<String> days,

        Integer dayOfMonth,

        @NotBlank(message = "Run time is required in HH:mm format")
        String runTime,

        String timezone,

        @NotNull(message = "Delivery mode is required")
        DeliveryType delivery,

        ReportFormat format,

        List<String> recipients,

        Boolean active
) {
    public ReportRequest(
            String name,
            ReportType type,
            ReportParamsDto params,
            ReportCadence cadence,
            List<String> days,
            Integer dayOfMonth,
            String runTime,
            String timezone,
            DeliveryType delivery,
            List<String> recipients,
            Boolean active
    ) {
        this(name, type, params, cadence, days, dayOfMonth, runTime, timezone, delivery, ReportFormat.CSV, recipients, active);
    }

    public ReportFormat effectiveFormat() {
        return format == null ? ReportFormat.CSV : format;
    }
}
