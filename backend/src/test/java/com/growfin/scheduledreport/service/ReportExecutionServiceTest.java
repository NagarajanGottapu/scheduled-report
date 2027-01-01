package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.exception.DeliveryException;
import com.growfin.scheduledreport.integration.EmailProvider;
import com.growfin.scheduledreport.integration.ReportStorageProvider;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.repository.SaleQueryRepository;
import com.growfin.scheduledreport.repository.SaleQueryRepository.ReportRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportExecutionServiceTest {

    @Mock ReportRunRepository runRepository;
    @Mock SaleQueryRepository saleQueryRepository;
    @Mock ReportStorageProvider storageProvider;
    @Mock EmailProvider emailProvider;
    @Mock ReportJobPublisher jobPublisher;
    @Mock ReportMetrics metrics;
    @Mock PlatformTransactionManager txManager;

    private ReportExecutionService service;

    @BeforeEach
    void setUp() {
        lenient().when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReportValidationService validation = new ReportValidationService(new ScheduleCalculator());
        ReportMapper mapper = new ReportMapper(new ObjectMapper(), new ScheduleCalculator(), validation);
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
        service = new ReportExecutionService(
                runRepository, saleQueryRepository, new CsvReportRenderer(),
                storageProvider, emailProvider, validation, mapper,
                jobPublisher, metrics, props, txManager
        );
    }

    private ReportRun queuedRun(Long id, DeliveryType delivery) {
        ReportRun run = new ReportRun();
        run.setId(id);
        run.setReportId(10L);
        run.setTrigger(RunTrigger.MANUAL);
        run.setStatus(RunStatus.QUEUED);
        run.setAttemptCount(0);
        run.setMaxAttempts(3);
        run.setParamsSnapshot("{\"lastDays\":7}");
        run.setTemplateVersion(1);
        run.setReportTypeSnapshot(ReportType.SALES_BY_REGION);
        run.setReportNameSnapshot("Weekly Sales");
        run.setDeliverySnapshot(delivery);
        run.setRecipientsSnapshot("lead@example.com");
        run.setTimezoneSnapshot("Asia/Kolkata");
        run.setCreatedAt(Instant.parse("2026-01-10T00:00:00Z"));
        return run;
    }

    @Test
    void executesEmailReportSuccessfully() {
        ReportRun run = queuedRun(1L, DeliveryType.EMAIL);
        when(runRepository.claimRun(eq(1L), eq(RunStatus.QUEUED), eq(RunStatus.RUNNING), any())).thenReturn(1);
        when(runRepository.findById(1L)).thenReturn(Optional.of(run));
        when(runRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(saleQueryRepository.streamReportRows(any(), any(), any(), anyInt(), any())).thenAnswer(inv -> {
            Consumer<ReportRow> c = inv.getArgument(4);
            c.accept(new ReportRow("APAC", 5, new BigDecimal("500.00")));
            return 1L;
        });

        service.execute(1L);

        verify(storageProvider).store(eq("reports/10/run-1.csv"), any(InputStream.class), anyLong(), eq("text/csv; charset=UTF-8"));
        verify(emailProvider).sendReportEmail(eq(List.of("lead@example.com")), contains("Weekly Sales"), contains("APAC"), eq("report-run-1.csv"), eq("text/csv; charset=UTF-8"), any());
        verify(metrics).recordCompleted(any());
        assertThat(run.getStatus()).isEqualTo(RunStatus.DONE);
        assertThat(run.getRowCount()).isEqualTo(1);
        assertThat(run.getAttemptCount()).isEqualTo(1);
        assertThat(run.getFileUploadedAt()).isNotNull();
        assertThat(run.getEmailSentAt()).isNotNull();
    }

    @Test
    void skipsDuplicateDeliveryWhenRunNotClaimed() {
        when(runRepository.claimRun(eq(99L), eq(RunStatus.QUEUED), eq(RunStatus.RUNNING), any())).thenReturn(0);
        when(runRepository.findById(99L)).thenReturn(Optional.empty());

        service.execute(99L);

        verifyNoInteractions(storageProvider, emailProvider, saleQueryRepository, jobPublisher);
    }

    @Test
    void smtpTimeoutSchedulesRetryAndPreservesUploadedFile() {
        ReportRun run = queuedRun(2L, DeliveryType.EMAIL);
        when(runRepository.claimRun(eq(2L), eq(RunStatus.QUEUED), eq(RunStatus.RUNNING), any())).thenReturn(1);
        when(runRepository.findById(2L)).thenReturn(Optional.of(run));
        when(runRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(saleQueryRepository.streamReportRows(any(), any(), any(), anyInt(), any())).thenReturn(0L);
        doThrow(new DeliveryException("SMTP connection timed out")).when(emailProvider)
                .sendReportEmail(anyList(), anyString(), anyString(), anyString(), anyString(), any());

        service.execute(2L);

        assertThat(run.getFileUploadedAt()).isNotNull();
        assertThat(run.getEmailSentAt()).isNull();
        assertThat(run.getStatus()).isEqualTo(RunStatus.QUEUED);
        assertThat(run.getAttemptCount()).isEqualTo(1);
        assertThat(run.getLastError()).contains("SMTP connection timed out");
        verify(metrics).recordRetried();
        verify(jobPublisher).publishRetry(eq(new ReportRunMessage(2L, 10L, 1)), eq(5_000L));
    }

    @Test
    void minio503ExhaustsRetriesAndMovesToDlq() {
        ReportRun run = queuedRun(3L, DeliveryType.STORE);
        run.setAttemptCount(2); // Next failure hits maxAttempts=3
        when(runRepository.claimRun(eq(3L), eq(RunStatus.QUEUED), eq(RunStatus.RUNNING), any())).thenReturn(1);
        when(runRepository.findById(3L)).thenReturn(Optional.of(run));
        when(runRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(saleQueryRepository.streamReportRows(any(), any(), any(), anyInt(), any())).thenReturn(0L);
        when(storageProvider.store(anyString(), any(), anyLong(), anyString()))
                .thenThrow(new DeliveryException("MinIO returned 503 Service Unavailable"));

        service.execute(3L);

        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(run.isInDlq()).isTrue();
        assertThat(run.getDlqReason()).contains("Exhausted 3 attempts");
        assertThat(run.getFinishedAt()).isNotNull();
        verify(metrics).recordFailed();
        verify(metrics).recordDlq();
        verify(jobPublisher).publishDeadLetter(eq(new ReportRunMessage(3L, 10L, 3)), contains("503"));
    }

    @Test
    void backoffAndErrorSanitizationWorkAsExpected() {
        assertThat(service.computeBackoffMs(1)).isEqualTo(5_000L);
        assertThat(service.computeBackoffMs(2)).isEqualTo(15_000L);
        assertThat(service.computeBackoffMs(5)).isEqualTo(30_000L);
        assertThat(service.sanitizeError(new RuntimeException("   "))).isEqualTo("RuntimeException");
        assertThat(service.sanitizeError(new RuntimeException("a".repeat(1200)))).hasSize(1000);
    }
}
