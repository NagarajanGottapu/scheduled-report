package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.exception.ConflictException;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DlqServiceTest {

    @Mock ReportRunRepository runRepository;
    @Mock ReportJobPublisher jobPublisher;
    @Mock ReportMetrics metrics;

    private DlqService dlqService;

    @BeforeEach
    void setUp() {
        ScheduleCalculator calc = new ScheduleCalculator();
        ReportMapper mapper = new ReportMapper(new ObjectMapper(), calc, new ReportValidationService(calc));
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
        dlqService = new DlqService(runRepository, mapper, jobPublisher, metrics, props);
    }

    @Test
    void replaysFailedRunAndPreservesAuditLink() {
        ReportRun original = new ReportRun();
        original.setId(90L);
        original.setReportId(12L);
        original.setTrigger(RunTrigger.SCHEDULED);
        original.setStatus(RunStatus.FAILED);
        original.setInDlq(true);
        original.setParamsSnapshot("{\"lastDays\":7}");
        original.setTemplateVersion(2);
        original.setReportTypeSnapshot(ReportType.TOP_CUSTOMERS);
        original.setReportNameSnapshot("Monthly Top");
        original.setDeliverySnapshot(DeliveryType.EMAIL);
        original.setRecipientsSnapshot("exec@example.com");
        original.setTimezoneSnapshot("America/New_York");

        when(runRepository.findById(90L)).thenReturn(Optional.of(original));
        when(runRepository.save(any())).thenAnswer(inv -> {
            ReportRun r = inv.getArgument(0);
            if (r.getId() == null) r.setId(91L);
            return r;
        });

        var replayed = dlqService.replay(90L);

        assertThat(original.isInDlq()).isFalse();
        assertThat(replayed.id()).isEqualTo(91L);
        assertThat(replayed.replayedFromRunId()).isEqualTo(90L);
        assertThat(replayed.status()).isEqualTo(RunStatus.QUEUED);
        assertThat(replayed.templateVersion()).isEqualTo(2);
        verify(jobPublisher).publish(any());
        verify(metrics).recordTriggered();
    }

    @Test
    void rejectsReplayForDoneOrUnknownRun() {
        ReportRun done = new ReportRun();
        done.setId(1L);
        done.setStatus(RunStatus.DONE);
        done.setInDlq(false);
        when(runRepository.findById(1L)).thenReturn(Optional.of(done));
        when(runRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> dlqService.replay(1L)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> dlqService.replay(999L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
