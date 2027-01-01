package com.growfin.scheduledreport.integration;

import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.exception.DeliveryException;
import com.growfin.scheduledreport.integration.EmailProvider;
import com.growfin.scheduledreport.integration.ReportStorageProvider;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.service.ReportExecutionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.InputStream;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class FaultInjectionIntegrationTest {

    @Autowired ReportDefinitionRepository reportRepository;
    @Autowired ReportRunRepository runRepository;
    @Autowired ReportExecutionService executionService;

    @MockitoBean ReportJobPublisher jobPublisher;
    @MockitoBean EmailProvider emailProvider;
    @MockitoBean ReportStorageProvider storageProvider;

    private ReportRun persistRun(DeliveryType delivery, int maxAttempts) {
        ReportDefinition def = new ReportDefinition();
        def.setName("Fault Injection Report");
        def.setType(ReportType.SALES_BY_REGION);
        def.setParams("{\"lastDays\":7}");
        def.setCadence(ReportCadence.DAILY);
        def.setRunTime("09:00");
        def.setTimezone("Europe/London");
        def.setDelivery(delivery);
        def.setRecipients(delivery == DeliveryType.EMAIL ? "ops@example.com" : null);
        def.setActive(true);
        def.setNextRunAt(Instant.now().plusSeconds(3600));
        def.setOwnerId("admin");
        def = reportRepository.save(def);

        ReportRun run = new ReportRun();
        run.setReportId(def.getId());
        run.setTrigger(RunTrigger.MANUAL);
        run.setStatus(RunStatus.QUEUED);
        run.setAttemptCount(0);
        run.setMaxAttempts(maxAttempts);
        run.setParamsSnapshot(def.getParams());
        run.setTemplateVersion(1);
        run.setReportTypeSnapshot(def.getType());
        run.setReportNameSnapshot(def.getName());
        run.setDeliverySnapshot(delivery);
        run.setRecipientsSnapshot(def.getRecipients());
        run.setTimezoneSnapshot(def.getTimezone());
        return runRepository.save(run);
    }

    @Test
    void smtpTimeoutRetriesWithoutReuploadingStoredCsv() {
        ReportRun run = persistRun(DeliveryType.EMAIL, 3);
        when(storageProvider.store(anyString(), any(InputStream.class), anyLong(), anyString()))
                .thenReturn("reports/" + run.getReportId() + "/run-" + run.getId() + ".csv");

        // Attempt 1: SMTP times out; Attempt 2: SMTP succeeds
        doThrow(new DeliveryException("SMTP Read timed out after 5000ms"))
                .doNothing()
                .when(emailProvider).sendReportEmail(anyList(), anyString(), anyString(), anyString(), anyString(), any());

        executionService.execute(run.getId());
        ReportRun afterFirst = runRepository.findById(run.getId()).orElseThrow();
        assertThat(afterFirst.getStatus()).isEqualTo(RunStatus.QUEUED);
        assertThat(afterFirst.getAttemptCount()).isEqualTo(1);
        assertThat(afterFirst.getFileUploadedAt()).isNotNull();
        assertThat(afterFirst.getEmailSentAt()).isNull();
        assertThat(afterFirst.getLastError()).contains("SMTP Read timed out");

        executionService.execute(run.getId());
        ReportRun afterSecond = runRepository.findById(run.getId()).orElseThrow();
        assertThat(afterSecond.getStatus()).isEqualTo(RunStatus.DONE);
        assertThat(afterSecond.getEmailSentAt()).isNotNull();
        assertThat(afterSecond.getLastError()).isNull();

        // Crucial idempotency assertion: storage upload happened only ONCE across retries
        verify(storageProvider, times(1)).store(anyString(), any(), anyLong(), anyString());
        verify(emailProvider, times(2)).sendReportEmail(anyList(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void minio503ExhaustsRetriesAndMarksFailedInDlq() {
        ReportRun run = persistRun(DeliveryType.STORE, 2);
        when(storageProvider.store(anyString(), any(InputStream.class), anyLong(), anyString()))
                .thenThrow(new DeliveryException("MinIO HTTP 503 Service Unavailable"));

        executionService.execute(run.getId());
        ReportRun mid = runRepository.findById(run.getId()).orElseThrow();
        assertThat(mid.getStatus()).isEqualTo(RunStatus.QUEUED);
        assertThat(mid.isInDlq()).isFalse();

        executionService.execute(run.getId());
        ReportRun terminal = runRepository.findById(run.getId()).orElseThrow();
        assertThat(terminal.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(terminal.isInDlq()).isTrue();
        assertThat(terminal.getAttemptCount()).isEqualTo(2);
        assertThat(terminal.getDlqReason()).contains("503");

        verify(jobPublisher, times(1)).publishRetry(any(), anyLong());
        verify(jobPublisher, times(1)).publishDeadLetter(any(), contains("503"));
    }
}
