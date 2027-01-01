package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.entity.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReportMapperTest {

    private final ScheduleCalculator calc = new ScheduleCalculator();
    private final ReportMapper mapper = new ReportMapper(new ObjectMapper(), calc, new ReportValidationService(calc));

    @Test
    void serializesAndDeserializesParamsIncludingDefaultsAndInvalidJson() {
        String json = mapper.serializeParams(new ReportParamsDto(14, 25, "EMEA"));
        ReportParamsDto parsed = mapper.deserializeParams(json);
        assertThat(parsed.lastDays()).isEqualTo(14);
        assertThat(parsed.limit()).isEqualTo(25);
        assertThat(parsed.region()).isEqualTo("EMEA");

        String nullJson = mapper.serializeParams(null);
        assertThat(mapper.deserializeParams(nullJson).effectiveLastDays()).isEqualTo(7);
        assertThat(mapper.deserializeParams(null).effectiveLimit()).isEqualTo(50);
        assertThat(mapper.deserializeParams("   ").effectiveLastDays()).isEqualTo(7);
        assertThat(mapper.deserializeParams("{not-json").effectiveLastDays()).isEqualTo(7);
    }

    @Test
    void mapsReportDefinitionWithAndWithoutLastRun() {
        ReportDefinition def = new ReportDefinition();
        def.setId(10L);
        def.setName("Weekly IST");
        def.setType(ReportType.SALES_BY_REGION);
        def.setParams("{\"lastDays\":7}");
        def.setCadence(ReportCadence.WEEKLY);
        def.setDays("MON,WED");
        def.setDayOfMonth(null);
        def.setRunTime("09:00");
        def.setTimezone("Asia/Kolkata");
        def.setDelivery(DeliveryType.EMAIL);
        def.setFormat(ReportFormat.SVG_CHART);
        def.setRecipients("a@example.com,b@example.com");
        def.setActive(true);
        def.setNextRunAt(Instant.parse("2026-01-05T03:30:00Z"));
        def.setOwnerId("manager");
        def.setTemplateVersion(2);

        var withoutLast = mapper.toReportResponse(def, null);
        assertThat(withoutLast.lastRun()).isNull();
        assertThat(withoutLast.format()).isEqualTo(ReportFormat.SVG_CHART);
        assertThat(withoutLast.days()).containsExactly("MON", "WED");
        assertThat(withoutLast.recipients()).containsExactly("a@example.com", "b@example.com");

        ReportRun lastRun = new ReportRun();
        lastRun.setId(55L);
        lastRun.setStatus(RunStatus.DONE);
        lastRun.setTrigger(RunTrigger.SCHEDULED);
        lastRun.setRowCount(4);
        lastRun.setLastError(null);
        lastRun.setFinishedAt(Instant.parse("2026-01-04T03:31:00Z"));
        lastRun.setCreatedAt(Instant.parse("2026-01-04T03:30:00Z"));

        var withLast = mapper.toReportResponse(def, lastRun);
        assertThat(withLast.lastRun()).isNotNull();
        assertThat(withLast.lastRun().runId()).isEqualTo(55L);
        assertThat(withLast.lastRun().status()).isEqualTo(RunStatus.DONE);
        assertThat(withLast.lastRun().rowCount()).isEqualTo(4);
    }

    @Test
    void snapshotsNewRunAndComputesDownloadableFlag() {
        ReportDefinition def = new ReportDefinition();
        def.setId(7L);
        def.setName("Audit");
        def.setType(ReportType.TOP_CUSTOMERS);
        def.setParams("{\"lastDays\":30,\"limit\":10}");
        def.setDelivery(DeliveryType.STORE);
        def.setFormat(ReportFormat.JSON);
        def.setRecipients(null);
        def.setTimezone("UTC");
        def.setTemplateVersion(3);

        Instant slot = Instant.parse("2026-01-01T00:00:00Z");
        ReportRun run = mapper.snapshotNewRun(def, RunTrigger.SCHEDULED, slot, 4, 99L);
        assertThat(run.getReportId()).isEqualTo(7L);
        assertThat(run.getTrigger()).isEqualTo(RunTrigger.SCHEDULED);
        assertThat(run.getScheduledFor()).isEqualTo(slot);
        assertThat(run.getStatus()).isEqualTo(RunStatus.QUEUED);
        assertThat(run.getAttemptCount()).isZero();
        assertThat(run.getMaxAttempts()).isEqualTo(4);
        assertThat(run.getTemplateVersion()).isEqualTo(3);
        assertThat(run.getFormatSnapshot()).isEqualTo(ReportFormat.JSON);
        assertThat(run.getReplayedFromRunId()).isEqualTo(99L);
        assertThat(run.isInDlq()).isFalse();

        assertThat(mapper.toRunResponse(run).downloadable()).isFalse();
        run.setStatus(RunStatus.DONE);
        run.setFileKey(" ");
        assertThat(mapper.toRunResponse(run).downloadable()).isFalse();
        run.setFileKey("reports/7/run-1.json");
        assertThat(mapper.toRunResponse(run).downloadable()).isTrue();

        assertThat(mapper.safeList(null)).isEmpty();
        assertThat(mapper.safeList(List.of("x"))).containsExactly("x");
    }
}
