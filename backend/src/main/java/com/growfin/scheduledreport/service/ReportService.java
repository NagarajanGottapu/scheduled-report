package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.*;
import com.growfin.scheduledreport.entity.ReportDefinition;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunTrigger;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ReportService {

    private final ReportDefinitionRepository reportRepository;
    private final ReportRunRepository runRepository;
    private final ReportValidationService validationService;
    private final ScheduleCalculator scheduleCalculator;
    private final ReportMapper mapper;
    private final ReportJobPublisher jobPublisher;
    private final ReportMetrics metrics;
    private final AppProperties appProperties;

    public ReportService(
            ReportDefinitionRepository reportRepository,
            ReportRunRepository runRepository,
            ReportValidationService validationService,
            ScheduleCalculator scheduleCalculator,
            ReportMapper mapper,
            ReportJobPublisher jobPublisher,
            ReportMetrics metrics,
            AppProperties appProperties
    ) {
        this.reportRepository = reportRepository;
        this.runRepository = runRepository;
        this.validationService = validationService;
        this.scheduleCalculator = scheduleCalculator;
        this.mapper = mapper;
        this.jobPublisher = jobPublisher;
        this.metrics = metrics;
        this.appProperties = appProperties;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReportResponse> listReports(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Page<ReportDefinition> result = reportRepository.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(safePage, safeSize));

        List<Long> ids = result.getContent().stream().map(ReportDefinition::getId).toList();
        Map<Long, ReportRun> latestByReport = ids.isEmpty()
                ? Map.of()
                : runRepository.findLatestRunsByReportIds(ids).stream()
                .collect(Collectors.toMap(ReportRun::getReportId, Function.identity(), (a, b) -> a.getId() >= b.getId() ? a : b));

        List<ReportResponse> content = result.getContent().stream()
                .map(r -> mapper.toReportResponse(r, latestByReport.get(r.getId())))
                .toList();

        return new PagedResponse<>(
                content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isFirst(),
                result.isLast()
        );
    }

    @Transactional(readOnly = true)
    public ReportResponse getReport(Long id) {
        ReportDefinition report = findEntityOrThrow(id);
        ReportRun lastRun = runRepository.findFirstByReportIdOrderByCreatedAtDescIdDesc(id).orElse(null);
        return mapper.toReportResponse(report, lastRun);
    }

    @Transactional
    public ReportResponse createReport(ReportRequest request, String ownerId) {
        ReportValidationService.ValidatedReportInput validated = validationService.validate(request);
        Instant now = Instant.now();

        ReportDefinition entity = new ReportDefinition();
        applyFields(entity, request, validated);
        entity.setOwnerId(ownerId);
        entity.setTemplateVersion(1);
        entity.setNextRunAt(scheduleCalculator.computeNextRunAt(
                entity.getCadence(),
                scheduleCalculator.parseDaysCsv(entity.getDays()),
                entity.getDayOfMonth(),
                entity.getRunTime(),
                entity.getTimezone(),
                now
        ));

        ReportDefinition saved = reportRepository.save(entity);
        return mapper.toReportResponse(saved, null);
    }

    @Transactional
    public ReportResponse updateReport(Long id, ReportRequest request) {
        ReportDefinition entity = findEntityOrThrow(id);
        ReportValidationService.ValidatedReportInput validated = validationService.validate(request);

        applyFields(entity, request, validated);
        entity.setTemplateVersion(entity.getTemplateVersion() + 1);
        entity.setNextRunAt(scheduleCalculator.computeNextRunAt(
                entity.getCadence(),
                scheduleCalculator.parseDaysCsv(entity.getDays()),
                entity.getDayOfMonth(),
                entity.getRunTime(),
                entity.getTimezone(),
                Instant.now()
        ));

        ReportDefinition saved = reportRepository.save(entity);
        ReportRun lastRun = runRepository.findFirstByReportIdOrderByCreatedAtDescIdDesc(id).orElse(null);
        return mapper.toReportResponse(saved, lastRun);
    }

    @Transactional
    public void deleteReport(Long id) {
        ReportDefinition entity = findEntityOrThrow(id);
        reportRepository.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<NextRunOccurrenceDto> getNextRuns(Long id, int count) {
        ReportDefinition entity = findEntityOrThrow(id);
        return scheduleCalculator.computeNextRuns(
                entity.getCadence(),
                scheduleCalculator.parseDaysCsv(entity.getDays()),
                entity.getDayOfMonth(),
                entity.getRunTime(),
                entity.getTimezone(),
                Instant.now(),
                count
        );
    }

    public List<NextRunOccurrenceDto> previewNextRuns(SchedulePreviewRequest request, int count) {
        return scheduleCalculator.computeNextRuns(
                request.cadence(),
                request.days(),
                request.dayOfMonth(),
                request.runTime(),
                request.timezone(),
                Instant.now(),
                count
        );
    }

    /**
     * Manual trigger: intentionally allowed even when active == false (paused reports).
     */
    @Transactional
    public ReportRunResponse triggerManualRun(Long id) {
        ReportDefinition report = findEntityOrThrow(id);
        ReportRun run = mapper.snapshotNewRun(
                report,
                RunTrigger.MANUAL,
                null,
                appProperties.runs().maxAttempts(),
                null
        );
        ReportRun saved = runRepository.save(run);
        jobPublisher.publish(new ReportRunMessage(saved.getId(), report.getId(), 0));
        metrics.recordTriggered();
        return mapper.toRunResponse(saved);
    }

    public ReportDefinition findEntityOrThrow(Long id) {
        return reportRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Report not found with id: " + id));
    }

    private void applyFields(
            ReportDefinition entity,
            ReportRequest req,
            ReportValidationService.ValidatedReportInput validated
    ) {
        entity.setName(req.name().trim());
        entity.setType(req.type());
        entity.setParams(mapper.serializeParams(validated.normalizedParams()));
        entity.setCadence(req.cadence());
        entity.setDays(validated.canonicalDaysCsv());
        entity.setDayOfMonth(validated.dayOfMonth());
        entity.setRunTime(req.runTime().trim());
        entity.setTimezone(validated.timezone());
        entity.setDelivery(req.delivery());
        entity.setFormat(req.effectiveFormat());
        entity.setRecipients(validated.canonicalRecipientsCsv());
        entity.setActive(req.active() == null || req.active());
    }
}
