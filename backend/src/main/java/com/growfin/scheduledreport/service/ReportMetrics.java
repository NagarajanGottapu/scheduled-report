package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.entity.OutboxStatus;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.repository.OutboxEventRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class ReportMetrics {

    private final Counter triggeredCounter;
    private final Counter completedCounter;
    private final Counter failedCounter;
    private final Counter retriedCounter;
    private final Counter dlqCounter;
    private final Timer executionTimer;

    public ReportMetrics(
            MeterRegistry registry,
            ReportRunRepository runRepository,
            OutboxEventRepository outboxEventRepository
    ) {
        this.triggeredCounter = Counter.builder("report_runs_triggered_total")
                .description("Total report runs triggered (scheduled + manual)")
                .register(registry);
        this.completedCounter = Counter.builder("report_runs_completed_total")
                .description("Total report runs completed successfully")
                .register(registry);
        this.failedCounter = Counter.builder("report_runs_failed_total")
                .description("Total report runs permanently failed")
                .register(registry);
        this.retriedCounter = Counter.builder("report_runs_retried_total")
                .description("Total report run retries scheduled")
                .register(registry);
        this.dlqCounter = Counter.builder("report_runs_dlq_total")
                .description("Total report runs routed to DLQ")
                .register(registry);
        this.executionTimer = Timer.builder("report_run_duration_seconds")
                .description("Duration of report run execution in seconds")
                .register(registry);

        Gauge.builder("report_runs_queued_gauge", runRepository, r -> r.countByStatus(RunStatus.QUEUED))
                .description("Current count of queued report runs")
                .register(registry);
        Gauge.builder("report_runs_dlq_gauge", runRepository, ReportRunRepository::countByInDlqTrue)
                .description("Current count of runs awaiting DLQ replay")
                .register(registry);
        Gauge.builder("outbox_pending_gauge", outboxEventRepository, r -> r.countByStatus(OutboxStatus.PENDING))
                .description("Pending outbox events awaiting RabbitMQ publish")
                .register(registry);
    }

    public void recordTriggered() { triggeredCounter.increment(); }
    public void recordCompleted(Duration duration) {
        completedCounter.increment();
        executionTimer.record(duration);
    }
    public void recordFailed() { failedCounter.increment(); }
    public void recordRetried() { retriedCounter.increment(); }
    public void recordDlq() { dlqCounter.increment(); }
}
