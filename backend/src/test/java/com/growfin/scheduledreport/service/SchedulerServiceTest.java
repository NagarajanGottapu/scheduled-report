package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SchedulerServiceTest {

    @Mock ReportDefinitionRepository reportRepository;
    @Mock ReportRunRepository runRepository;
    @Mock ReportJobPublisher jobPublisher;
    @Mock ReportMetrics metrics;

    private SchedulerService scheduler;

    @BeforeEach
    void setUp() {
        ScheduleCalculator calc = new ScheduleCalculator();
        ReportValidationService val = new ReportValidationService(calc);
        ReportMapper mapper = new ReportMapper(new ObjectMapper(), calc, val);
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("secret-key-at-least-32-characters-long", 60),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(true, 10000, 25),
                new AppProperties.Outbox(true, 1000, 50),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail("mock", "from@example.com"),
                new AppProperties.Storage("memory", "./tmp", new AppProperties.Storage.Minio("http://x", "a", "b", "c", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
        scheduler = new SchedulerService(reportRepository, runRepository, calc, mapper, jobPublisher, metrics, props);
    }

    private ReportDefinition dueReport(Instant slot) {
        ReportDefinition r = new ReportDefinition();
        r.setId(7L);
        r.setName("Daily IST");
        r.setType(ReportType.SALES_BY_REGION);
        r.setParams("{\"lastDays\":7}");
        r.setCadence(ReportCadence.DAILY);
        r.setRunTime("09:00");
        r.setTimezone("Asia/Kolkata");
        r.setDelivery(DeliveryType.EMAIL);
        r.setRecipients("lead@example.com");
        r.setActive(true);
        r.setNextRunAt(slot);
        return r;
    }

    @Test
    void queuesDueReportAndAdvancesNextRunAt() {
        Instant slot = Instant.parse("2026-01-10T03:30:00Z");
        ReportDefinition report = dueReport(slot);
        when(reportRepository.lockDueReports(slot, 25)).thenReturn(List.of(report));
        when(runRepository.existsByReportIdAndScheduledForAndTrigger(7L, slot, RunTrigger.SCHEDULED)).thenReturn(false);
        when(runRepository.saveAndFlush(any())).thenAnswer(inv -> {
            ReportRun r = inv.getArgument(0);
            r.setId(101L);
            return r;
        });

        int queued = scheduler.claimAndQueueDueReports(slot);

        assertThat(queued).isEqualTo(1);
        assertThat(report.getNextRunAt()).isEqualTo(Instant.parse("2026-01-11T03:30:00Z"));
        verify(jobPublisher).publish(any());
        verify(metrics).recordTriggered();
        verify(reportRepository).save(report);
    }

    @Test
    void skipsDuplicateSlotAlreadyPresentOrConstraintViolation() {
        Instant slot = Instant.parse("2026-01-10T03:30:00Z");
        ReportDefinition r1 = dueReport(slot);
        when(reportRepository.lockDueReports(slot, 25)).thenReturn(List.of(r1));
        when(runRepository.existsByReportIdAndScheduledForAndTrigger(7L, slot, RunTrigger.SCHEDULED)).thenReturn(true);

        assertThat(scheduler.claimAndQueueDueReports(slot)).isZero();
        verifyNoInteractions(jobPublisher);

        ReportDefinition r2 = dueReport(slot);
        when(reportRepository.lockDueReports(slot, 25)).thenReturn(List.of(r2));
        when(runRepository.existsByReportIdAndScheduledForAndTrigger(7L, slot, RunTrigger.SCHEDULED)).thenReturn(false);
        when(runRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThat(scheduler.claimAndQueueDueReports(slot)).isZero();
        verifyNoInteractions(jobPublisher);
        assertThat(r2.getNextRunAt()).isEqualTo(Instant.parse("2026-01-11T03:30:00Z"));
    }
}
