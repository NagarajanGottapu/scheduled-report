package com.growfin.scheduledreport.config;

import com.growfin.scheduledreport.entity.*;
import com.growfin.scheduledreport.repository.ReportDefinitionRepository;
import com.growfin.scheduledreport.repository.ReportRunRepository;
import com.growfin.scheduledreport.service.ScheduleCalculator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Seeds rich sample sales, report definitions, and run history (including a DLQ failure)
 * exclusively in the Docker-free `local` profile so localhost previews work immediately.
 */
@Component
@Profile("local")
public class LocalDemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalDemoDataSeeder.class);

    private final JdbcTemplate jdbcTemplate;
    private final ReportDefinitionRepository reportRepository;
    private final ReportRunRepository runRepository;
    private final ScheduleCalculator scheduleCalculator;

    public LocalDemoDataSeeder(
            JdbcTemplate jdbcTemplate,
            ReportDefinitionRepository reportRepository,
            ReportRunRepository runRepository,
            ScheduleCalculator scheduleCalculator
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.reportRepository = reportRepository;
        this.runRepository = runRepository;
        this.scheduleCalculator = scheduleCalculator;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer saleCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sale", Integer.class);
        if (saleCount == null || saleCount == 0) {
            String[] regions = {"APAC", "EMEA", "NA", "LATAM"};
            String[] products = {"CashFlow Pro", "Collections AI", "Treasury Core", "Invoice Sync", "AR Analytics", "Dispute Hub"};
            Instant now = Instant.now();
            for (int i = 1; i <= 240; i++) {
                jdbcTemplate.update(
                        "INSERT INTO sale (region, product, customer, amount, sold_at) VALUES (?, ?, ?, ?, ?)",
                        regions[i % regions.length],
                        products[i % products.length],
                        "Account-" + String.format("%03d", (i % 40) + 1),
                        BigDecimal.valueOf(250 + (i * 137L) % 12500L).divide(BigDecimal.ONE),
                        Timestamp.from(now.minus(i % 90, ChronoUnit.DAYS).minus(i % 20, ChronoUnit.HOURS))
                );
            }
            log.info("[LOCAL DEMO] Seeded 240 sample sales rows");
        }

        if (reportRepository.count() == 0) {
            Instant now = Instant.now();
            ReportDefinition r1 = saveReport(
                    "Weekly sales by region (IST)", ReportType.SALES_BY_REGION,
                    "{\"lastDays\":7}", ReportCadence.WEEKLY, "MON", null, "09:00",
                    "Asia/Kolkata", DeliveryType.EMAIL, ReportFormat.SVG_CHART, "sales-india@example.com", true, now);
            ReportDefinition r2 = saveReport(
                    "Daily product revenue (UK)", ReportType.SALES_BY_PRODUCT,
                    "{\"lastDays\":30}", ReportCadence.DAILY, null, null, "08:30",
                    "Europe/London", DeliveryType.STORE, ReportFormat.CSV, null, true, now);
            ReportDefinition r3 = saveReport(
                    "Monthly top customers (US East)", ReportType.TOP_CUSTOMERS,
                    "{\"lastDays\":30,\"limit\":15}", ReportCadence.MONTHLY, null, 1, "09:00",
                    "America/New_York", DeliveryType.EMAIL, ReportFormat.HTML_TABLE, "exec-us@example.com,revops@example.com", true, now);
            ReportDefinition r4 = saveReport(
                    "Paused APAC audit snapshot", ReportType.SALES_BY_REGION,
                    "{\"lastDays\":90,\"region\":\"APAC\"}", ReportCadence.WEEKLY, "FRI", null, "18:00",
                    "Asia/Kolkata", DeliveryType.STORE, ReportFormat.JSON, null, false, now);

            // Seed a realistic failed/DLQ run so failure highlighting & DLQ Replay shine immediately
            ReportRun dlqRun = new ReportRun();
            dlqRun.setReportId(r3.getId());
            dlqRun.setTrigger(RunTrigger.SCHEDULED);
            dlqRun.setScheduledFor(now.minus(1, ChronoUnit.DAYS));
            dlqRun.setStatus(RunStatus.FAILED);
            dlqRun.setAttemptCount(3);
            dlqRun.setMaxAttempts(3);
            dlqRun.setParamsSnapshot(r3.getParams());
            dlqRun.setTemplateVersion(1);
            dlqRun.setReportTypeSnapshot(r3.getType());
            dlqRun.setReportNameSnapshot(r3.getName());
            dlqRun.setDeliverySnapshot(r3.getDelivery());
            dlqRun.setRecipientsSnapshot(r3.getRecipients());
            dlqRun.setTimezoneSnapshot(r3.getTimezone());
            dlqRun.setLastError("SMTP connection timed out after 5000ms (simulated local DLQ sample)");
            dlqRun.setInDlq(true);
            dlqRun.setDlqReason("Exhausted 3 attempts: SMTP timeout");
            dlqRun.setStartedAt(now.minus(1, ChronoUnit.DAYS));
            dlqRun.setFinishedAt(now.minus(1, ChronoUnit.DAYS).plusSeconds(12));
            runRepository.save(dlqRun);

            log.info("[LOCAL DEMO] Seeded {} reports (ids: {}, {}, {}, {}) + 1 sample DLQ run",
                    4, r1.getId(), r2.getId(), r3.getId(), r4.getId());
        }
    }

    private ReportDefinition saveReport(
            String name, ReportType type, String params, ReportCadence cadence,
            String days, Integer dom, String runTime, String tz,
            DeliveryType delivery, ReportFormat format, String recipients, boolean active, Instant now
    ) {
        ReportDefinition d = new ReportDefinition();
        d.setName(name);
        d.setType(type);
        d.setParams(params);
        d.setCadence(cadence);
        d.setDays(days);
        d.setDayOfMonth(dom);
        d.setRunTime(runTime);
        d.setTimezone(tz);
        d.setDelivery(delivery);
        d.setFormat(format);
        d.setRecipients(recipients);
        d.setActive(active);
        d.setOwnerId("manager");
        d.setTemplateVersion(1);
        List<String> dayList = scheduleCalculator.parseDaysCsv(days);
        d.setNextRunAt(scheduleCalculator.computeNextRunAt(cadence, dayList, dom, runTime, tz, now));
        return reportRepository.save(d);
    }
}
