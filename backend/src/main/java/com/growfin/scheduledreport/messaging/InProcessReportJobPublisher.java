package com.growfin.scheduledreport.messaging;

import com.growfin.scheduledreport.service.ReportExecutionService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * In-process async executor for Docker-free local demos (SPRING_PROFILES_ACTIVE=local).
 * Production/Docker deployments always use app.queue.mode=rabbit with RabbitMQ + Outbox.
 */
@Component
@ConditionalOnProperty(name = "app.queue.mode", havingValue = "in-process")
public class InProcessReportJobPublisher implements ReportJobPublisher {

    private static final Logger log = LoggerFactory.getLogger(InProcessReportJobPublisher.class);

    private final ReportExecutionService executionService;
    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);

    public InProcessReportJobPublisher(@Lazy ReportExecutionService executionService) {
        this.executionService = executionService;
    }

    @Override
    public void publish(ReportRunMessage message) {
        executor.schedule(() -> executionService.execute(message.runId()), 1200, TimeUnit.MILLISECONDS);
        log.info("[LOCAL QUEUE] Scheduled async execution for runId={}", message.runId());
    }

    @Override
    public void publishRetry(ReportRunMessage message, long delayMs) {
        executor.schedule(() -> executionService.execute(message.runId()), Math.max(500L, delayMs), TimeUnit.MILLISECONDS);
    }

    @Override
    public void publishDeadLetter(ReportRunMessage message, String reason) {
        log.warn("[LOCAL DLQ] runId={} routed to DLQ: {}", message.runId(), reason);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
