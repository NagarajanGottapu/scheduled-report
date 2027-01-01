package com.growfin.scheduledreport.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "report_run")
public class ReportRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_id", nullable = false)
    private Long reportId;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private RunTrigger trigger;

    @Column(name = "scheduled_for")
    private Instant scheduledFor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RunStatus status;

    @Column(name = "row_count")
    private Integer rowCount;

    @Column(name = "file_key", length = 255)
    private String fileKey;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 3;

    @Column(name = "params_snapshot", nullable = false, columnDefinition = "TEXT")
    private String paramsSnapshot;

    @Column(name = "template_version", nullable = false)
    private int templateVersion = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "report_type_snapshot", nullable = false, length = 40)
    private ReportType reportTypeSnapshot;

    @Column(name = "report_name_snapshot", nullable = false, length = 150)
    private String reportNameSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_snapshot", nullable = false, length = 20)
    private DeliveryType deliverySnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "format_snapshot", nullable = false, length = 20)
    private ReportFormat formatSnapshot = ReportFormat.CSV;

    @Column(name = "recipients_snapshot", columnDefinition = "TEXT")
    private String recipientsSnapshot;

    @Column(name = "timezone_snapshot", nullable = false, length = 64)
    private String timezoneSnapshot;

    @Column(name = "file_uploaded_at")
    private Instant fileUploadedAt;

    @Column(name = "email_sent_at")
    private Instant emailSentAt;

    @Column(name = "in_dlq", nullable = false)
    private boolean inDlq = false;

    @Column(name = "dlq_reason", columnDefinition = "TEXT")
    private String dlqReason;

    @Column(name = "replayed_from_run_id")
    private Long replayedFromRunId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getReportId() { return reportId; }
    public void setReportId(Long reportId) { this.reportId = reportId; }

    public RunTrigger getTrigger() { return trigger; }
    public void setTrigger(RunTrigger trigger) { this.trigger = trigger; }

    public Instant getScheduledFor() { return scheduledFor; }
    public void setScheduledFor(Instant scheduledFor) { this.scheduledFor = scheduledFor; }

    public RunStatus getStatus() { return status; }
    public void setStatus(RunStatus status) { this.status = status; }

    public Integer getRowCount() { return rowCount; }
    public void setRowCount(Integer rowCount) { this.rowCount = rowCount; }

    public String getFileKey() { return fileKey; }
    public void setFileKey(String fileKey) { this.fileKey = fileKey; }

    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }

    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }

    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }

    public String getParamsSnapshot() { return paramsSnapshot; }
    public void setParamsSnapshot(String paramsSnapshot) { this.paramsSnapshot = paramsSnapshot; }

    public int getTemplateVersion() { return templateVersion; }
    public void setTemplateVersion(int templateVersion) { this.templateVersion = templateVersion; }

    public ReportType getReportTypeSnapshot() { return reportTypeSnapshot; }
    public void setReportTypeSnapshot(ReportType reportTypeSnapshot) { this.reportTypeSnapshot = reportTypeSnapshot; }

    public String getReportNameSnapshot() { return reportNameSnapshot; }
    public void setReportNameSnapshot(String reportNameSnapshot) { this.reportNameSnapshot = reportNameSnapshot; }

    public DeliveryType getDeliverySnapshot() { return deliverySnapshot; }
    public void setDeliverySnapshot(DeliveryType deliverySnapshot) { this.deliverySnapshot = deliverySnapshot; }

    public ReportFormat getFormatSnapshot() { return formatSnapshot; }
    public void setFormatSnapshot(ReportFormat formatSnapshot) { this.formatSnapshot = formatSnapshot == null ? ReportFormat.CSV : formatSnapshot; }

    public String getRecipientsSnapshot() { return recipientsSnapshot; }
    public void setRecipientsSnapshot(String recipientsSnapshot) { this.recipientsSnapshot = recipientsSnapshot; }

    public String getTimezoneSnapshot() { return timezoneSnapshot; }
    public void setTimezoneSnapshot(String timezoneSnapshot) { this.timezoneSnapshot = timezoneSnapshot; }

    public Instant getFileUploadedAt() { return fileUploadedAt; }
    public void setFileUploadedAt(Instant fileUploadedAt) { this.fileUploadedAt = fileUploadedAt; }

    public Instant getEmailSentAt() { return emailSentAt; }
    public void setEmailSentAt(Instant emailSentAt) { this.emailSentAt = emailSentAt; }

    public boolean isInDlq() { return inDlq; }
    public void setInDlq(boolean inDlq) { this.inDlq = inDlq; }

    public String getDlqReason() { return dlqReason; }
    public void setDlqReason(String dlqReason) { this.dlqReason = dlqReason; }

    public Long getReplayedFromRunId() { return replayedFromRunId; }
    public void setReplayedFromRunId(Long replayedFromRunId) { this.replayedFromRunId = replayedFromRunId; }

    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
