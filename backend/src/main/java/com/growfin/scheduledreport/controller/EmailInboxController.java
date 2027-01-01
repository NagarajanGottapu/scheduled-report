package com.growfin.scheduledreport.controller;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.SentEmailDto;
import com.growfin.scheduledreport.dto.SentEmailHistoryDto;
import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.exception.ResourceNotFoundException;
import com.growfin.scheduledreport.integration.MockEmailProvider;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.service.ReportValidationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/emails")
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
public class EmailInboxController {

    private final ObjectProvider<MockEmailProvider> mockEmailProvider;
    private final AppProperties appProperties;
    private final ReportRunRepository runRepository;
    private final ReportValidationService validationService;

    public EmailInboxController(
            ObjectProvider<MockEmailProvider> mockEmailProvider,
            AppProperties appProperties,
            ReportRunRepository runRepository,
            ReportValidationService validationService
    ) {
        this.mockEmailProvider = mockEmailProvider;
        this.appProperties = appProperties;
        this.runRepository = runRepository;
        this.validationService = validationService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> listEmails() {
        MockEmailProvider mock = mockEmailProvider.getIfAvailable();
        if (mock == null) {
            List<ReportRun> sentRuns = runRepository
                    .findByDeliverySnapshotAndEmailSentAtIsNotNullOrderByEmailSentAtDescIdDesc(
                            DeliveryType.EMAIL,
                            PageRequest.of(0, 50)
                    )
                    .getContent();

            List<SentEmailHistoryDto> history = sentRuns.stream()
                    .map(run -> new SentEmailHistoryDto(
                            run.getId(),
                            run.getReportId(),
                            run.getReportNameSnapshot(),
                            run.getFormatSnapshot(),
                            run.getTrigger(),
                            validationService.parseRecipientsCsv(run.getRecipientsSnapshot()),
                            run.getRowCount(),
                            run.getStatus() == RunStatus.DONE && run.getFileKey() != null && !run.getFileKey().isBlank(),
                            run.getEmailSentAt()
                    ))
                    .toList();

            return ResponseEntity.ok(Map.of(
                    "mode", "smtp",
                    "provider", appProperties.mail().provider(),
                    "emails", List.of(),
                    "history", history
            ));
        }

        List<SentEmailDto> emails = mock.listNewestFirst();
        return ResponseEntity.ok(Map.of(
                "mode", "mock",
                "provider", appProperties.mail().provider(),
                "emails", emails,
                "history", List.of()
        ));
    }

    @GetMapping("/{id}/attachment")
    public ResponseEntity<byte[]> downloadAttachment(@PathVariable Long id) {
        MockEmailProvider mock = mockEmailProvider.getIfAvailable();
        if (mock == null) {
            throw new ResourceNotFoundException("Local inbox attachments are only available in mock mail mode (use /api/runs/{runId}/download or Mailpit for SMTP mode).");
        }
        MockEmailProvider.SentEmail email = mock.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email not found with id: " + id));
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(email.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(email.contentType()))
                .body(email.attachment());
    }
}
