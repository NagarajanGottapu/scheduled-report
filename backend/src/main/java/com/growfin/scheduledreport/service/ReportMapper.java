package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.dto.*;
import com.growfin.scheduledreport.entity.ReportDefinition;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ReportMapper {

    private final ObjectMapper objectMapper;
    private final ScheduleCalculator scheduleCalculator;
    private final ReportValidationService validationService;

    public ReportMapper(
            ObjectMapper objectMapper,
            ScheduleCalculator scheduleCalculator,
            ReportValidationService validationService
    ) {
        this.objectMapper = objectMapper;
        this.scheduleCalculator = scheduleCalculator;
        this.validationService = validationService;
    }

    public String serializeParams(ReportParamsDto params) {
        try {
            return objectMapper.writeValueAsString(params == null ? new ReportParamsDto(7, 50, null) : params);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize report params", ex);
        }
    }

    public ReportParamsDto deserializeParams(String json) {
        if (json == null || json.isBlank()) {
            return new ReportParamsDto(7, 50, null);
        }
        try {
            return objectMapper.readValue(json, ReportParamsDto.class);
        } catch (JsonProcessingException ex) {
            return new ReportParamsDto(7, 50, null);
        }
    }

    public ReportResponse toReportResponse(ReportDefinition entity, ReportRun lastRun) {
        LastRunSummaryDto lastSummary = lastRun == null ? null : new LastRunSummaryDto(
                lastRun.getId(),
                lastRun.getStatus(),
                lastRun.getTrigger(),
                lastRun.getRowCount(),
                lastRun.getLastError(),
                lastRun.getFinishedAt(),
                lastRun.getCreatedAt()
        );
        return new ReportResponse(
                entity.getId(),
                entity.getName(),
                entity.getType(),
                deserializeParams(entity.getParams()),
                entity.getCadence(),
                scheduleCalculator.parseDaysCsv(entity.getDays()),
                entity.getDayOfMonth(),
                entity.getRunTime(),
                entity.getTimezone(),
                entity.getDelivery(),
                entity.getFormat(),
                validationService.parseRecipientsCsv(entity.getRecipients()),
                entity.isActive(),
                entity.getNextRunAt(),
                entity.getOwnerId(),
                entity.getTemplateVersion(),
                lastSummary,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public ReportRunResponse toRunResponse(ReportRun run) {
        boolean downloadable = run.getStatus() == RunStatus.DONE
                && run.getFileKey() != null
                && !run.getFileKey().isBlank();
        return new ReportRunResponse(
                run.getId(),
                run.getReportId(),
                run.getReportNameSnapshot(),
                run.getReportTypeSnapshot(),
                run.getTrigger(),
                run.getScheduledFor(),
                run.getStatus(),
                run.getRowCount(),
                run.getFileKey(),
                downloadable,
                run.getLastError(),
                run.getAttemptCount(),
                run.getMaxAttempts(),
                run.getParamsSnapshot(),
                run.getTemplateVersion(),
                run.getDeliverySnapshot(),
                run.getFormatSnapshot(),
                run.getTimezoneSnapshot(),
                run.isInDlq(),
                run.getDlqReason(),
                run.getReplayedFromRunId(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.getCreatedAt()
        );
    }

    public ReportRun snapshotNewRun(
            ReportDefinition report,
            com.growfin.scheduledreport.entity.RunTrigger trigger,
            java.time.Instant scheduledFor,
            int maxAttempts,
            Long replayedFromRunId
    ) {
        ReportRun run = new ReportRun();
        run.setReportId(report.getId());
        run.setTrigger(trigger);
        run.setScheduledFor(scheduledFor);
        run.setStatus(RunStatus.QUEUED);
        run.setAttemptCount(0);
        run.setMaxAttempts(maxAttempts);
        run.setParamsSnapshot(report.getParams());
        run.setTemplateVersion(report.getTemplateVersion());
        run.setReportTypeSnapshot(report.getType());
        run.setReportNameSnapshot(report.getName());
        run.setDeliverySnapshot(report.getDelivery());
        run.setFormatSnapshot(report.getFormat());
        run.setRecipientsSnapshot(report.getRecipients());
        run.setTimezoneSnapshot(report.getTimezone());
        run.setInDlq(false);
        run.setReplayedFromRunId(replayedFromRunId);
        return run;
    }

    public List<String> safeList(List<String> items) {
        return items == null ? List.of() : items;
    }
}
