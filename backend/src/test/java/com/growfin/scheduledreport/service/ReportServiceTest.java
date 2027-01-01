package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.dto.ReportRequest;
import com.growfin.scheduledreport.dto.SchedulePreviewRequest;
import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock ReportDefinitionRepository reportRepository;
    @Mock ReportRunRepository runRepository;
    @Mock ReportJobPublisher jobPublisher;
    @Mock ReportMetrics metrics;

    private ReportService service;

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
        service = new ReportService(reportRepository, runRepository, val, calc, mapper, jobPublisher, metrics, props);
    }

    private ReportRequest validRequest(boolean active) {
        return new ReportRequest(
                "Weekly Region",
                ReportType.SALES_BY_REGION,
                new ReportParamsDto(7, 50, null),
                ReportCadence.WEEKLY,
                List.of("MON"),
                null,
                "09:00",
                "Asia/Kolkata",
                DeliveryType.EMAIL,
                List.of("lead@example.com"),
                active
        );
    }

    @Test
    void createUpdateListDeleteLifecycle() {
        when(reportRepository.save(any())).thenAnswer(inv -> {
            ReportDefinition d = inv.getArgument(0);
            if (d.getId() == null) d.setId(12L);
            return d;
        });
        when(reportRepository.findById(12L)).thenAnswer(inv -> {
            ReportDefinition d = new ReportDefinition();
            d.setId(12L);
            d.setName("Weekly Region");
            d.setType(ReportType.SALES_BY_REGION);
            d.setParams("{\"lastDays\":7}");
            d.setCadence(ReportCadence.WEEKLY);
            d.setDays("MON");
            d.setRunTime("09:00");
            d.setTimezone("Asia/Kolkata");
            d.setDelivery(DeliveryType.EMAIL);
            d.setRecipients("lead@example.com");
            d.setActive(true);
            d.setTemplateVersion(1);
            d.setNextRunAt(Instant.now().plusSeconds(3600));
            return Optional.of(d);
        });

        var created = service.createReport(validRequest(true), "manager");
        assertThat(created.id()).isEqualTo(12L);
        assertThat(created.templateVersion()).isEqualTo(1);
        assertThat(created.nextRunAt()).isAfter(Instant.now());

        var updated = service.updateReport(12L, validRequest(false));
        assertThat(updated.templateVersion()).isEqualTo(2);
        assertThat(updated.active()).isFalse();

        assertThat(service.getNextRuns(12L, 5)).hasSize(5);
        assertThat(service.previewNextRuns(new SchedulePreviewRequest(ReportCadence.DAILY, null, null, "09:00", "UTC"), 5)).hasSize(5);

        ReportDefinition d = new ReportDefinition();
        d.setId(12L);
        d.setName("Weekly Region");
        d.setType(ReportType.SALES_BY_REGION);
        d.setParams("{\"lastDays\":7}");
        d.setCadence(ReportCadence.DAILY);
        d.setRunTime("09:00");
        d.setTimezone("UTC");
        d.setDelivery(DeliveryType.STORE);
        d.setNextRunAt(Instant.now().plusSeconds(60));
        when(reportRepository.findAllByOrderByCreatedAtDescIdDesc(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(d)));
        when(runRepository.findLatestRunsByReportIds(List.of(12L))).thenReturn(List.of());

        var page = service.listReports(0, 20);
        assertThat(page.content()).hasSize(1);

        service.deleteReport(12L);
        verify(reportRepository).delete(any(ReportDefinition.class));
    }

    @Test
    void manualTriggerWorksEvenForPausedReport() {
        ReportDefinition paused = new ReportDefinition();
        paused.setId(5L);
        paused.setName("Paused Snapshot");
        paused.setType(ReportType.SALES_BY_PRODUCT);
        paused.setParams("{\"lastDays\":30}");
        paused.setCadence(ReportCadence.DAILY);
        paused.setRunTime("08:00");
        paused.setTimezone("Europe/London");
        paused.setDelivery(DeliveryType.STORE);
        paused.setActive(false);
        paused.setTemplateVersion(3);

        when(reportRepository.findById(5L)).thenReturn(Optional.of(paused));
        when(runRepository.save(any())).thenAnswer(inv -> {
            ReportRun r = inv.getArgument(0);
            r.setId(501L);
            return r;
        });

        var run = service.triggerManualRun(5L);
        assertThat(run.id()).isEqualTo(501L);
        assertThat(run.trigger()).isEqualTo(RunTrigger.MANUAL);
        assertThat(run.status()).isEqualTo(RunStatus.QUEUED);
        assertThat(run.templateVersion()).isEqualTo(3);
        verify(jobPublisher).publish(any());
        verify(metrics).recordTriggered();
    }

    @Test
    void unknownReportThrowsNotFound() {
        when(reportRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getReport(404L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
