package com.growfin.scheduledreport.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportParamsDto(
        Integer lastDays,
        Integer limit,
        String region
) {
    public int effectiveLastDays() {
        return lastDays == null ? 7 : lastDays;
    }

    public int effectiveLimit() {
        return limit == null ? 50 : limit;
    }
}
