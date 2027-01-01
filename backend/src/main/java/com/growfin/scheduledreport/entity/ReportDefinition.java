package com.growfin.scheduledreport.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "report_definition")
public class ReportDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ReportType type;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String params;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportCadence cadence;

    @Column(length = 64)
    private String days;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "run_time", nullable = false, length = 5)
    private String runTime;

    @Column(nullable = false, length = 64)
    private String timezone = "Asia/Kolkata";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryType delivery;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportFormat format = ReportFormat.CSV;

    @Column(columnDefinition = "TEXT")
    private String recipients;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "next_run_at", nullable = false)
    private Instant nextRunAt;

    @Column(name = "owner_id", nullable = false, length = 80)
    private String ownerId;

    @Column(name = "template_version", nullable = false)
    private int templateVersion = 1;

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

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public ReportType getType() { return type; }
    public void setType(ReportType type) { this.type = type; }

    public String getParams() { return params; }
    public void setParams(String params) { this.params = params; }

    public ReportCadence getCadence() { return cadence; }
    public void setCadence(ReportCadence cadence) { this.cadence = cadence; }

    public String getDays() { return days; }
    public void setDays(String days) { this.days = days; }

    public Integer getDayOfMonth() { return dayOfMonth; }
    public void setDayOfMonth(Integer dayOfMonth) { this.dayOfMonth = dayOfMonth; }

    public String getRunTime() { return runTime; }
    public void setRunTime(String runTime) { this.runTime = runTime; }

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public DeliveryType getDelivery() { return delivery; }
    public void setDelivery(DeliveryType delivery) { this.delivery = delivery; }

    public ReportFormat getFormat() { return format; }
    public void setFormat(ReportFormat format) { this.format = format == null ? ReportFormat.CSV : format; }

    public String getRecipients() { return recipients; }
    public void setRecipients(String recipients) { this.recipients = recipients; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getNextRunAt() { return nextRunAt; }
    public void setNextRunAt(Instant nextRunAt) { this.nextRunAt = nextRunAt; }

    public String getOwnerId() { return ownerId; }
    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }

    public int getTemplateVersion() { return templateVersion; }
    public void setTemplateVersion(int templateVersion) { this.templateVersion = templateVersion; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
