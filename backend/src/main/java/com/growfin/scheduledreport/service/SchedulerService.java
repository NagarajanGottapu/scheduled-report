package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.ReportDefinition;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunTrigger;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class SchedulerService {

    private static final Logger log = LoggerFactory.getLogger(SchedulerService.class);

    private final ReportDefinitionRepository reportRepository;
    private final ReportRunRepository runRepository;
    private final ScheduleCalculator scheduleCalculator;
    private final ReportMapper mapper;
    private final ReportJobPublisher jobPublisher;
    private final ReportMetrics metrics;
    private final AppProperties appProperties;

    public SchedulerService(
            ReportDefinitionRepository reportRepository,
            ReportRunRepository runRepository,
            ScheduleCalculator scheduleCalculator,
            ReportMapper mapper,
            ReportJobPublisher jobPublisher,
            ReportMetrics metrics,
            AppProperties appProperties
    ) {
        this.reportRepository = reportRepository;
        this.runRepository = runRepository;
        this.scheduleCalculator = scheduleCalculator;
        this.mapper = mapper;
        this.jobPublisher = jobPublisher;
        this.metrics = metrics;
        this.appProperties = appProperties;
    }
    /*Runs this method repeatedly, waiting 10000ms (10 seconds) after the previous execution finishes before starting the next one.
     Using fixedDelay instead of fixedRate prevents overlapping polls if a batch takes longer than 10 seconds.
     */
    @Scheduled(fixedDelayString = "${app.scheduler.poll-interval-ms:10000}")
    @Transactional
    public void scheduledPoll() {
        if (!appProperties.scheduler().enabled()) { //so you can turn scheduling off on worker-only instances or during tests.
            return;
        }
        claimAndQueueDueReports(Instant.now());
    }

    /**
     * Multi-instance safe claim + double-fenced enqueue:
     * 1) FOR UPDATE SKIP LOCKED ensures concurrent replicas claim disjoint reports.
     * 2) Unique index (report_id, scheduled_for) WHERE trigger_type = 'SCHEDULED' prevents duplicates.
     * 3) Advances next_run_at strictly past max(now, scheduledFor) to avoid storming missed runs.
     */
    @Transactional
    public int claimAndQueueDueReports(Instant now) {
        List<ReportDefinition> due = reportRepository.lockDueReports(now, appProperties.scheduler().batchSize());
        int queued = 0;

        for (ReportDefinition report : due) {
            Instant scheduledFor = report.getNextRunAt();
            Instant advanceAfter = scheduledFor.isAfter(now) ? scheduledFor : now;

            if (!runRepository.existsByReportIdAndScheduledForAndTrigger(report.getId(), scheduledFor, RunTrigger.SCHEDULED)) {
                try {
                    ReportRun run = mapper.snapshotNewRun(
                            report,
                            RunTrigger.SCHEDULED,
                            scheduledFor,
                            appProperties.runs().maxAttempts(),
                            null
                    );
                    ReportRun saved = runRepository.saveAndFlush(run);// check for duplicate if it missed before.
                    jobPublisher.publish(new ReportRunMessage(saved.getId(), report.getId(), 0));
                    metrics.recordTriggered();
                    queued++;
                    log.info("Queued scheduled run id={} for report id={} slot={}", saved.getId(), report.getId(), scheduledFor);
                } catch (DataIntegrityViolationException dup) {
                    log.info("Duplicate scheduled run fenced by DB constraint for report id={} slot={}", report.getId(), scheduledFor);
                }
            }

            Instant nextRun = scheduleCalculator.computeNextRunAt(
                    report.getCadence(),
                    scheduleCalculator.parseDaysCsv(report.getDays()),
                    report.getDayOfMonth(),
                    report.getRunTime(),
                    report.getTimezone(),
                    advanceAfter
            );
            report.setNextRunAt(nextRun);
            reportRepository.save(report);
        }

        return queued;
    }
}
