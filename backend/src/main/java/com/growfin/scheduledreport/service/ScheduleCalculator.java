package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.NextRunOccurrenceDto;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ScheduleCalculator {

    private static final DateTimeFormatter LOCAL_DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z");
    private static final Map<String, DayOfWeek> DAY_ALIASES = Map.ofEntries(
            Map.entry("MON", DayOfWeek.MONDAY),
            Map.entry("MONDAY", DayOfWeek.MONDAY),
            Map.entry("TUE", DayOfWeek.TUESDAY),
            Map.entry("TUESDAY", DayOfWeek.TUESDAY),
            Map.entry("WED", DayOfWeek.WEDNESDAY),
            Map.entry("WEDNESDAY", DayOfWeek.WEDNESDAY),
            Map.entry("THU", DayOfWeek.THURSDAY),
            Map.entry("THURSDAY", DayOfWeek.THURSDAY),
            Map.entry("FRI", DayOfWeek.FRIDAY),
            Map.entry("FRIDAY", DayOfWeek.FRIDAY),
            Map.entry("SAT", DayOfWeek.SATURDAY),
            Map.entry("SATURDAY", DayOfWeek.SATURDAY),
            Map.entry("SUN", DayOfWeek.SUNDAY),
            Map.entry("SUNDAY", DayOfWeek.SUNDAY)
    );

    public Instant computeNextRunAt(
            ReportCadence cadence,
            Collection<String> days,
            Integer dayOfMonth,
            String runTime,
            String timezone,
            Instant afterUtc
    ) {
        return computeNextRuns(cadence, days, dayOfMonth, runTime, timezone, afterUtc, 1)
                .getFirst()
                .utc();
    }

    public List<NextRunOccurrenceDto> computeNextRuns(
            ReportCadence cadence,
            Collection<String> days,
            Integer dayOfMonth,
            String runTime,
            String timezone,
            Instant afterUtc,
            int count
    ) {
        if (count <= 0) {
            return List.of();
        }
        ZoneId zone = parseZoneId(timezone);
        LocalTime localTime = parseRunTime(runTime);
        List<NextRunOccurrenceDto> results = new ArrayList<>(count);

        Instant cursor = afterUtc;
        for (int i = 0; i < count; i++) {
            ZonedDateTime next = nextOccurrence(cadence, days, dayOfMonth, localTime, zone, cursor);
            Instant nextUtc = next.toInstant();
            results.add(new NextRunOccurrenceDto(nextUtc, next.format(LOCAL_DISPLAY), zone.getId()));
            // Advance strictly past the scheduled slot so fall-back DST overlap cannot repeat the same run
            cursor = nextUtc.plusSeconds(60);
        }
        return results;
    }

    public List<String> parseDaysCsv(String daysCsv) {
        if (daysCsv == null || daysCsv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(daysCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .toList();
    }

    public Set<DayOfWeek> normalizeWeeklyDays(Collection<String> days) {
        if (days == null || days.isEmpty()) {
            throw new BadRequestException("Weekly cadence requires at least one day",
                    Map.of("days", "Select at least one day of the week"));
        }
        Set<DayOfWeek> result = new TreeSet<>();
        for (String raw : days) {
            if (raw == null || raw.isBlank()) continue;
            DayOfWeek dow = DAY_ALIASES.get(raw.trim().toUpperCase(Locale.ROOT));
            if (dow == null) {
                throw new BadRequestException("Invalid weekday: " + raw,
                        Map.of("days", "Use valid weekday codes: MON, TUE, WED, THU, FRI, SAT, SUN"));
            }
            result.add(dow);
        }
        if (result.isEmpty()) {
            throw new BadRequestException("Weekly cadence requires at least one day",
                    Map.of("days", "Select at least one day of the week"));
        }
        return result;
    }

    public String toCanonicalDaysCsv(Collection<String> days) {
        return normalizeWeeklyDays(days).stream()
                .map(d -> d.name().substring(0, 3))
                .collect(Collectors.joining(","));
    }

    public ZoneId parseZoneId(String timezone) {
        String candidate = (timezone == null || timezone.isBlank()) ? "Asia/Kolkata" : timezone.trim();
        try {
            return ZoneId.of(candidate);
        } catch (DateTimeException ex) {
            throw new BadRequestException("Invalid timezone: " + candidate,
                    Map.of("timezone", "Must be a valid IANA timezone (e.g. Asia/Kolkata, Europe/London, America/New_York)"));
        }
    }

    public LocalTime parseRunTime(String runTime) {
        if (runTime == null || !runTime.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw new BadRequestException("Invalid runTime format",
                    Map.of("runTime", "Must be in 24-hour HH:mm format (00:00 to 23:59)"));
        }
        return LocalTime.parse(runTime);
    }

    private ZonedDateTime nextOccurrence(
            ReportCadence cadence,
            Collection<String> days,
            Integer dayOfMonth,
            LocalTime localTime,
            ZoneId zone,
            Instant afterUtc
    ) {
        ZonedDateTime ref = afterUtc.atZone(zone);
        LocalDate candidateDate = ref.toLocalDate();

        return switch (cadence) {
            case DAILY -> {
                ZonedDateTime candidate = ZonedDateTime.of(candidateDate, localTime, zone);
                if (!candidate.toInstant().isAfter(afterUtc)) {
                    candidate = ZonedDateTime.of(candidateDate.plusDays(1), localTime, zone);
                }
                yield candidate;
            }
            case WEEKLY -> {
                Set<DayOfWeek> targetDays = normalizeWeeklyDays(days);
                for (int offset = 0; offset <= 7; offset++) {
                    LocalDate date = candidateDate.plusDays(offset);
                    if (targetDays.contains(date.getDayOfWeek())) {
                        ZonedDateTime candidate = ZonedDateTime.of(date, localTime, zone);
                        if (candidate.toInstant().isAfter(afterUtc)) {
                            yield candidate;
                        }
                    }
                }
                throw new IllegalStateException("Could not compute next WEEKLY occurrence");
            }
            case MONTHLY -> {
                if (dayOfMonth == null || dayOfMonth < 1 || dayOfMonth > 28) {
                    throw new BadRequestException("Invalid dayOfMonth",
                            Map.of("dayOfMonth", "Monthly cadence requires dayOfMonth between 1 and 28"));
                }
                YearMonth ym = YearMonth.from(candidateDate);
                ZonedDateTime candidate = ZonedDateTime.of(ym.atDay(dayOfMonth), localTime, zone);
                if (!candidate.toInstant().isAfter(afterUtc)) {
                    candidate = ZonedDateTime.of(ym.plusMonths(1).atDay(dayOfMonth), localTime, zone);
                }
                yield candidate;
            }
        };
    }
}
