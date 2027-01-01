package com.growfin.scheduledreport.messaging;

public record ReportRunMessage(
        Long runId,
        Long reportId,
        int attempt
) {}
