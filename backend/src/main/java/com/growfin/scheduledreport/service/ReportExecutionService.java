package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.config.AppProperties;
import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportFormat;
import com.growfin.scheduledreport.entity.ReportRun;
import com.growfin.scheduledreport.entity.RunStatus;
import com.growfin.scheduledreport.integration.EmailProvider;
import com.growfin.scheduledreport.integration.ReportStorageProvider;
import com.growfin.scheduledreport.messaging.ReportJobPublisher;
import com.growfin.scheduledreport.messaging.ReportRunMessage;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.repository.SaleQueryRepository;
import com.growfin.scheduledreport.repository.SaleQueryRepository.ReportRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class ReportExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ReportExecutionService.class);
    private static final int MAX_HTML_PREVIEW_ROWS = 20;
    private static final int MAX_ERROR_LEN = 1000;

    private final ReportRunRepository runRepository;
    private final SaleQueryRepository saleQueryRepository;
    private final CsvReportRenderer renderer;
    private final ReportStorageProvider storageProvider;
    private final EmailProvider emailProvider;
    private final ReportValidationService validationService;
    private final ReportMapper mapper;
    private final ReportJobPublisher jobPublisher;
    private final ReportMetrics metrics;
    private final AppProperties appProperties;
    private final TransactionTemplate txTemplate;

    public ReportExecutionService(
            ReportRunRepository runRepository,
            SaleQueryRepository saleQueryRepository,
            CsvReportRenderer renderer,
            ReportStorageProvider storageProvider,
            EmailProvider emailProvider,
            ReportValidationService validationService,
            ReportMapper mapper,
            ReportJobPublisher jobPublisher,
            ReportMetrics metrics,
            AppProperties appProperties,
            PlatformTransactionManager txManager
    ) {
        this.runRepository = runRepository;
        this.saleQueryRepository = saleQueryRepository;
        this.renderer = renderer;
        this.storageProvider = storageProvider;
        this.emailProvider = emailProvider;
        this.validationService = validationService;
        this.mapper = mapper;
        this.jobPublisher = jobPublisher;
        this.metrics = metrics;
        this.appProperties = appProperties;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public void execute(Long runId) {
        Instant claimTime = Instant.now();
        //Instead of putting @Transactional on the entire execute() method, this class uses txTemplate to run short, separate database transactions only when updating the report_run table.
        Integer claimed = txTemplate.execute(status ->
                runRepository.claimRun(runId, RunStatus.QUEUED, RunStatus.RUNNING, claimTime));//Atomically flips the run's status from QUEUED → RUNNING in PostgreSQL.

        if (claimed == null || claimed == 0) {
            Optional<ReportRun> existing = runRepository.findById(runId);
            if (existing.isEmpty()) {
                log.warn("Skipping unknown report_run id={}", runId);
            } else {
                log.info("Skipping duplicate/non-queued delivery for run id={} status={}", runId, existing.get().getStatus());
            }
            return;
        }

        ReportRun run = runRepository.findById(runId).orElseThrow();
        Instant startedAt = run.getStartedAt() == null ? claimTime : run.getStartedAt();
        ReportFormat format = run.getFormatSnapshot() == null ? ReportFormat.CSV : run.getFormatSnapshot();
        Path tempArtifact = null;

        try {
            ReportParamsDto params = mapper.deserializeParams(run.getParamsSnapshot());
            Instant referenceTime = run.getScheduledFor() != null ? run.getScheduledFor() : run.getCreatedAt();
            String fileKey = run.getFileKey() != null && !run.getFileKey().isBlank()
                    ? run.getFileKey()
                    : "reports/" + run.getReportId() + "/run-" + run.getId() + format.getExtension();

            long rowCount = run.getRowCount() == null ? 0 : run.getRowCount();
            BigDecimal grandTotal = BigDecimal.ZERO;
            List<ReportRow> previewRows = new ArrayList<>(MAX_HTML_PREVIEW_ROWS);
            String svgChart = null;
            Instant generatedAt = Instant.now();

            boolean needsArtifact = run.getFileUploadedAt() == null
                    || (run.getDeliverySnapshot() == DeliveryType.EMAIL && run.getEmailSentAt() == null);

            if (needsArtifact) {
                Path appTempRoot = Path.of(appProperties.storage().localDir()).toAbsolutePath().normalize().resolve(".tmp");
                Files.createDirectories(appTempRoot);
                Path privateTempDir = Files.createTempDirectory(appTempRoot, "sr-report-");
                privateTempDir.toFile().setReadable(true, true);
                privateTempDir.toFile().setWritable(true, true);
                privateTempDir.toFile().setExecutable(true, true);
                tempArtifact = privateTempDir.resolve("report-run-" + run.getId() + format.getExtension());
                final BigDecimal[] totalAcc = {BigDecimal.ZERO};

                if (format == ReportFormat.CSV) {
                    try (BufferedWriter writer = Files.newBufferedWriter(tempArtifact, StandardCharsets.UTF_8)) {
                        writer.write(renderer.headerFor(run.getReportTypeSnapshot()));
                        rowCount = saleQueryRepository.streamReportRows(
                                run.getReportTypeSnapshot(),
                                params,
                                referenceTime,
                                appProperties.runs().csvFetchSize(),
                                row -> {
                                    try {
                                        writer.write(renderer.formatRow(row));
                                    } catch (IOException io) {
                                        throw new UncheckedIOException(io);
                                    }
                                    if (row.totalAmount() != null) {
                                        totalAcc[0] = totalAcc[0].add(row.totalAmount());
                                    }
                                    if (previewRows.size() < MAX_HTML_PREVIEW_ROWS) {
                                        previewRows.add(row);
                                    }
                                }
                        );
                    }
                    grandTotal = totalAcc[0];
                } else {
                    List<ReportRow> collected = new ArrayList<>();
                    rowCount = saleQueryRepository.streamReportRows(
                            run.getReportTypeSnapshot(),
                            params,
                            referenceTime,
                            appProperties.runs().csvFetchSize(),
                            row -> {
                                collected.add(row);
                                if (row.totalAmount() != null) {
                                    totalAcc[0] = totalAcc[0].add(row.totalAmount());
                                }
                                if (previewRows.size() < MAX_HTML_PREVIEW_ROWS) {
                                    previewRows.add(row);
                                }
                            }
                    );
                    grandTotal = totalAcc[0];
                    String content = switch (format) {
                        case JSON -> renderer.buildJsonReport(
                                run.getReportNameSnapshot(), run.getReportTypeSnapshot(),
                                run.getTimezoneSnapshot(), generatedAt, rowCount, grandTotal, collected);
                        case HTML_TABLE -> renderer.buildHtmlSummary(
                                run.getReportNameSnapshot(), run.getReportTypeSnapshot(),
                                run.getTimezoneSnapshot(), generatedAt, rowCount, grandTotal, collected);
                        case SVG_CHART -> {
                            svgChart = renderer.buildSvgBarChart(
                                    run.getReportNameSnapshot(), run.getReportTypeSnapshot(),
                                    run.getTimezoneSnapshot(), generatedAt, grandTotal, collected);
                            yield svgChart;
                        }
                        case CSV -> "";
                    };
                    Files.writeString(tempArtifact, content, StandardCharsets.UTF_8);
                }
            }

            if (run.getFileUploadedAt() == null) {
                long size = Files.size(tempArtifact);
                try (InputStream in = Files.newInputStream(tempArtifact)) {
                    storageProvider.store(fileKey, in, size, format.getContentType());
                }
                int finalRowCount = (int) Math.min(rowCount, Integer.MAX_VALUE);
                Instant uploadedAt = Instant.now();
                txTemplate.executeWithoutResult(status -> {
                    ReportRun r = runRepository.findById(runId).orElseThrow();
                    r.setFileKey(fileKey);
                    r.setRowCount(finalRowCount);
                    r.setFileUploadedAt(uploadedAt);
                    runRepository.save(r);
                });
                run.setFileKey(fileKey);
                run.setRowCount(finalRowCount);
                run.setFileUploadedAt(uploadedAt);
            }

            if (run.getDeliverySnapshot() == DeliveryType.EMAIL && run.getEmailSentAt() == null) {
                List<String> recipients = validationService.parseRecipientsCsv(run.getRecipientsSnapshot());
                String subject = "[Scheduled Report] " + run.getReportNameSnapshot()
                        + " [" + format.name() + "] (Run #" + run.getId() + ")";
                String html = renderer.buildHtmlSummary(
                        run.getReportNameSnapshot(),
                        run.getReportTypeSnapshot(),
                        run.getTimezoneSnapshot(),
                        generatedAt,
                        rowCount,
                        grandTotal,
                        previewRows,
                        svgChart
                );
                String attachmentName = "report-run-" + run.getId() + format.getExtension();
                try (InputStream in = Files.newInputStream(tempArtifact)) {
                    emailProvider.sendReportEmail(recipients, subject, html, attachmentName, format.getContentType(), in);
                }
                Instant sentAt = Instant.now();
                txTemplate.executeWithoutResult(status -> {
                    ReportRun r = runRepository.findById(runId).orElseThrow();
                    r.setEmailSentAt(sentAt);
                    runRepository.save(r);
                });
            }

            Instant finishedAt = Instant.now();
            int finalRows = (int) Math.min(rowCount, Integer.MAX_VALUE);
            txTemplate.executeWithoutResult(status -> {
                ReportRun r = runRepository.findById(runId).orElseThrow();
                r.setStatus(RunStatus.DONE);
                r.setRowCount(finalRows);
                r.setFileKey(fileKey);
                r.setAttemptCount(r.getAttemptCount() + 1);
                r.setLastError(null);
                r.setInDlq(false);
                r.setDlqReason(null);
                r.setFinishedAt(finishedAt);
                runRepository.save(r);
            });

            metrics.recordCompleted(Duration.between(startedAt, finishedAt));
            log.info("Completed report run id={} reportId={} format={} rows={}", runId, run.getReportId(), format, finalRows);
        } catch (Exception ex) {
            handleFailure(runId, ex);
        } finally {
            if (tempArtifact != null) {
                try {
                    Files.deleteIfExists(tempArtifact);
                    Path parent = tempArtifact.getParent();
                    if (parent != null && parent.getFileName() != null
                            && parent.getFileName().toString().startsWith("sr-report-")) {
                        Files.deleteIfExists(parent);
                    }
                } catch (IOException ignored) {
                    // Best-effort temp cleanup
                }
            }
        }
    }

    private void handleFailure(Long runId, Exception ex) {
        String sanitized = sanitizeError(ex);
        log.warn("Report run id={} failed: {}", runId, sanitized);

        ReportRun updated = txTemplate.execute(status -> {
            ReportRun r = runRepository.findById(runId).orElse(null);
            if (r == null) {
                return null;
            }
            int nextAttempt = r.getAttemptCount() + 1;
            r.setAttemptCount(nextAttempt);
            r.setLastError(sanitized);

            if (nextAttempt < r.getMaxAttempts()) {
                r.setStatus(RunStatus.QUEUED);
            } else {
                r.setStatus(RunStatus.FAILED);
                r.setInDlq(true);
                r.setDlqReason("Exhausted " + r.getMaxAttempts() + " attempts: " + sanitized);
                r.setFinishedAt(Instant.now());
            }
            return runRepository.save(r);
        });

        if (updated == null) {
            return;
        }

        ReportRunMessage message = new ReportRunMessage(updated.getId(), updated.getReportId(), updated.getAttemptCount());
        if (updated.getStatus() == RunStatus.QUEUED) {
            long delayMs = computeBackoffMs(updated.getAttemptCount());
            metrics.recordRetried();
            jobPublisher.publishRetry(message, delayMs);
            log.info("Scheduled retry #{} for run id={} in {}ms", updated.getAttemptCount(), runId, delayMs);
        } else {
            metrics.recordFailed();
            metrics.recordDlq();
            jobPublisher.publishDeadLetter(message, updated.getDlqReason());
            log.error("Run id={} exhausted retries and moved to DLQ", runId);
        }
    }

    long computeBackoffMs(int attemptCount) {
        return switch (attemptCount) {
            case 1 -> 5_000L;
            case 2 -> 15_000L;
            default -> 30_000L;
        };
    }

    String sanitizeError(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            msg = ex.getClass().getSimpleName();
        }
        msg = msg.replaceAll("\\s+", " ").trim();
        return msg.length() > MAX_ERROR_LEN ? msg.substring(0, MAX_ERROR_LEN) : msg;
    }
}
