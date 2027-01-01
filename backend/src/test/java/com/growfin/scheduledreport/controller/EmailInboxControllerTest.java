package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.integration.MockEmailProvider;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.service.ReportValidationService;
import com.growfin.scheduledreport.service.ScheduleCalculator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EmailInboxControllerTest {

    private final ReportValidationService validationService = new ReportValidationService(new ScheduleCalculator());

    private AppProperties props(String mailProvider) {
        return new AppProperties(
                new AppProperties.Jwt("test-secret-key-must-be-at-least-32-chars", 30),
                new AppProperties.Cors(List.of("*")),
                new AppProperties.Scheduler(false, 10000, 10),
                new AppProperties.Outbox(false, 1000, 10),
                new AppProperties.Runs(3, 1000),
                new AppProperties.Mail(mailProvider, "from@example.com"),
                new AppProperties.Storage("local", "./tmp",
                        new AppProperties.Storage.Minio("http://x", "a", "b", "c", 5242880)),
                new AppProperties.Seed(false, "", "", "")
        );
    }

    @Test
    void returnsPostgresHistoryInSmtpModeWhenMockProviderAbsent() {
        @SuppressWarnings("unchecked")
        ObjectProvider<MockEmailProvider> op = mock(ObjectProvider.class);
        when(op.getIfAvailable()).thenReturn(null);

        ReportRun sentRun = new ReportRun();
        sentRun.setId(42L);
        sentRun.setReportId(5L);
        sentRun.setReportNameSnapshot("Weekly Sales");
        sentRun.setFormatSnapshot(ReportFormat.SVG_CHART);
        sentRun.setTrigger(RunTrigger.SCHEDULED);
        sentRun.setStatus(RunStatus.DONE);
        sentRun.setFileKey("reports/5/run-42.svg");
        sentRun.setRecipientsSnapshot("lead@example.com,ops@example.com");
        sentRun.setRowCount(4);
        sentRun.setEmailSentAt(Instant.parse("2026-12-31T16:15:13Z"));

        ReportRunRepository runRepository = mock(ReportRunRepository.class);
        when(runRepository.findByDeliverySnapshotAndEmailSentAtIsNotNullOrderByEmailSentAtDescIdDesc(
                eq(DeliveryType.EMAIL), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(sentRun)));

        EmailInboxController controller = new EmailInboxController(op, props("smtp"), runRepository, validationService);
        var res = controller.listEmails();
        assertThat(res.getBody()).containsEntry("mode", "smtp");
        @SuppressWarnings("unchecked")
        List<?> history = (List<?>) res.getBody().get("history");
        assertThat(history).hasSize(1);
        assertThatThrownBy(() -> controller.downloadAttachment(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listsAndDownloadsMockEmails() {
        MockEmailProvider mockProvider = new MockEmailProvider();
        mockProvider.sendReportEmail(
                List.of("u@example.com"), "Test", "<p>Body</p>", "out.svg",
                "image/svg+xml; charset=UTF-8",
                new ByteArrayInputStream("<svg/>".getBytes(StandardCharsets.UTF_8))
        );

        @SuppressWarnings("unchecked")
        ObjectProvider<MockEmailProvider> op = mock(ObjectProvider.class);
        when(op.getIfAvailable()).thenReturn(mockProvider);
        ReportRunRepository runRepository = mock(ReportRunRepository.class);

        EmailInboxController controller = new EmailInboxController(op, props("mock"), runRepository, validationService);
        var list = controller.listEmails();
        assertThat(list.getBody()).containsEntry("mode", "mock");

        var dl = controller.downloadAttachment(1L);
        assertThat(new String(dl.getBody(), StandardCharsets.UTF_8)).isEqualTo("<svg/>");
        assertThatThrownBy(() -> controller.downloadAttachment(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
