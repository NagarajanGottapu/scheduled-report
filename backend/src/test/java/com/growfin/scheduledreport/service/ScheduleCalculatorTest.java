package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.NextRunOccurrenceDto;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class ScheduleCalculatorTest {

    private final ScheduleCalculator calculator = new ScheduleCalculator();

    @Test
    void dailyInAsiaKolkataConvertsToUtcCorrectly() {
        // 2026-01-10 02:00 UTC is 07:30 IST -> next 09:00 IST is 03:30 UTC same day
        Instant after = Instant.parse("2026-01-10T02:00:00Z");
        Instant next = calculator.computeNextRunAt(ReportCadence.DAILY, List.of(), null, "09:00", "Asia/Kolkata", after);
        assertThat(next).isEqualTo(Instant.parse("2026-01-10T03:30:00Z"));
    }

    @Test
    void dailyPastRunTimeAdvancesToTomorrow() {
        Instant after = Instant.parse("2026-01-10T03:30:00Z"); // exactly 09:00 IST
        Instant next = calculator.computeNextRunAt(ReportCadence.DAILY, List.of(), null, "09:00", "Asia/Kolkata", after);
        assertThat(next).isEqualTo(Instant.parse("2026-01-11T03:30:00Z"));
    }

    @Test
    void europeLondonHandlesDstTransitionFromGmtToBst() {
        // UK clocks spring forward on Sunday 2026-03-29 at 01:00 UTC
        Instant before = Instant.parse("2026-03-28T08:00:00Z");
        List<NextRunOccurrenceDto> runs = calculator.computeNextRuns(
                ReportCadence.DAILY, List.of(), null, "09:00", "Europe/London", before, 3);

        assertThat(runs).hasSize(3);
        assertThat(runs.get(0).utc()).isEqualTo(Instant.parse("2026-03-28T09:00:00Z")); // GMT
        assertThat(runs.get(1).utc()).isEqualTo(Instant.parse("2026-03-29T08:00:00Z")); // BST
        assertThat(runs.get(2).utc()).isEqualTo(Instant.parse("2026-03-30T08:00:00Z")); // BST
        assertThat(runs.get(1).local()).contains("BST");
    }

    @Test
    void americaNewYorkHandlesDstFallBackWithoutDuplicateSlot() {
        // US clocks fall back on Sunday 2026-11-01 at 02:00 EDT -> 01:00 EST
        Instant after = Instant.parse("2026-10-31T12:00:00Z");
        List<NextRunOccurrenceDto> runs = calculator.computeNextRuns(
                ReportCadence.DAILY, List.of(), null, "01:30", "America/New_York", after, 3);

        assertThat(runs).hasSize(3);
        assertThat(runs.get(0).utc()).isEqualTo(Instant.parse("2026-11-01T05:30:00Z")); // EDT (UTC-4)
        assertThat(runs.get(1).utc()).isEqualTo(Instant.parse("2026-11-02T06:30:00Z")); // EST (UTC-5)
        assertThat(runs.get(2).utc()).isEqualTo(Instant.parse("2026-11-03T06:30:00Z")); // EST (UTC-5)
    }

    @Test
    void weeklyReturnsFiveSortedOccurrencesMatchingChosenDays() {
        // 2026-01-05 is Monday
        Instant after = Instant.parse("2026-01-05T00:00:00Z");
        List<NextRunOccurrenceDto> runs = calculator.computeNextRuns(
                ReportCadence.WEEKLY, List.of("MON", "WED"), null, "09:00", "UTC", after, 5);

        assertThat(runs).extracting(NextRunOccurrenceDto::utc).containsExactly(
                Instant.parse("2026-01-05T09:00:00Z"),
                Instant.parse("2026-01-07T09:00:00Z"),
                Instant.parse("2026-01-12T09:00:00Z"),
                Instant.parse("2026-01-14T09:00:00Z"),
                Instant.parse("2026-01-19T09:00:00Z")
        );
    }

    @Test
    void monthlyAdvancesToNextMonthWhenDayPassed() {
        Instant after = Instant.parse("2026-01-20T10:00:00Z");
        List<NextRunOccurrenceDto> runs = calculator.computeNextRuns(
                ReportCadence.MONTHLY, List.of(), 15, "09:00", "UTC", after, 2);

        assertThat(runs.get(0).utc()).isEqualTo(Instant.parse("2026-02-15T09:00:00Z"));
        assertThat(runs.get(1).utc()).isEqualTo(Instant.parse("2026-03-15T09:00:00Z"));
    }

    @Test
    void monthlyRejectsOutOfRangeDay() {
        Instant after = Instant.parse("2026-01-01T00:00:00Z");
        assertThatThrownBy(() -> calculator.computeNextRunAt(
                ReportCadence.MONTHLY, List.of(), 29, "09:00", "UTC", after))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> calculator.computeNextRunAt(
                ReportCadence.MONTHLY, List.of(), 0, "09:00", "UTC", after))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void weeklyRejectsEmptyOrUnknownDays() {
        assertThatThrownBy(() -> calculator.toCanonicalDaysCsv(List.of()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> calculator.toCanonicalDaysCsv(List.of("FUNDAY")))
                .isInstanceOf(BadRequestException.class);
        assertThat(calculator.toCanonicalDaysCsv(List.of("wed", "monday"))).isEqualTo("MON,WED");
    }

    @Test
    void rejectsInvalidRunTimeAndTimezone() {
        assertThatThrownBy(() -> calculator.parseRunTime("25:00")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> calculator.parseRunTime("9:00")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> calculator.parseRunTime(null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> calculator.parseZoneId("Mars/Olympus")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void parseHelpersHandleBlankAndZeroCount() {
        assertThat(calculator.parseDaysCsv(null)).isEmpty();
        assertThat(calculator.parseDaysCsv(" mon , fri ")).containsExactly("MON", "FRI");
        assertThat(calculator.computeNextRuns(ReportCadence.DAILY, List.of(), null, "09:00", "UTC", Instant.now(), 0)).isEmpty();
        assertThat(calculator.parseZoneId("")).isEqualTo(java.time.ZoneId.of("Asia/Kolkata"));
    }
}
