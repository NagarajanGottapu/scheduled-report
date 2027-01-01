package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.dto.ReportRequest;
import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

@Service
public class ReportValidationService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");

    private final ScheduleCalculator scheduleCalculator;

    public ReportValidationService(ScheduleCalculator scheduleCalculator) {
        this.scheduleCalculator = scheduleCalculator;
    }

    public record ValidatedReportInput(
            String canonicalDaysCsv,
            Integer dayOfMonth,
            String timezone,
            String canonicalRecipientsCsv,
            ReportParamsDto normalizedParams
    ) {}

    public ValidatedReportInput validate(ReportRequest req) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();

        String timezone = "Asia/Kolkata";
        try {
            timezone = scheduleCalculator.parseZoneId(req.timezone()).getId();
        } catch (BadRequestException ex) {
            fieldErrors.putAll(ex.getFieldErrors());
        }

        try {
            scheduleCalculator.parseRunTime(req.runTime());
        } catch (BadRequestException ex) {
            fieldErrors.putAll(ex.getFieldErrors());
        }

        String canonicalDays = null;
        Integer dayOfMonth = null;
        if (req.cadence() == ReportCadence.WEEKLY) {
            try {
                canonicalDays = scheduleCalculator.toCanonicalDaysCsv(req.days());
            } catch (BadRequestException ex) {
                fieldErrors.putAll(ex.getFieldErrors());
            }
        } else if (req.cadence() == ReportCadence.MONTHLY) {
            if (req.dayOfMonth() == null || req.dayOfMonth() < 1 || req.dayOfMonth() > 28) {
                fieldErrors.put("dayOfMonth", "Monthly cadence requires dayOfMonth between 1 and 28");
            } else {
                dayOfMonth = req.dayOfMonth();
            }
        }

        String canonicalRecipients = null;
        if (req.delivery() == DeliveryType.EMAIL) {
            List<String> cleaned = cleanEmails(req.recipients());
            if (cleaned.isEmpty()) {
                fieldErrors.put("recipients", "At least one valid email recipient is required when delivery is EMAIL");
            } else {
                List<String> invalid = cleaned.stream()
                        .filter(e -> !EMAIL_PATTERN.matcher(e).matches())
                        .toList();
                if (!invalid.isEmpty()) {
                    fieldErrors.put("recipients", "Invalid email address(es): " + String.join(", ", invalid));
                } else {
                    canonicalRecipients = String.join(",", cleaned);
                }
            }
        }

        ReportParamsDto params = req.params() == null ? new ReportParamsDto(7, 50, null) : req.params();
        int lastDays = params.effectiveLastDays();
        if (lastDays < 1 || lastDays > 366) {
            fieldErrors.put("params.lastDays", "lastDays must be between 1 and 366");
        }
        int limit = params.effectiveLimit();
        if (limit < 1 || limit > 1000) {
            fieldErrors.put("params.limit", "limit must be between 1 and 1000");
        }
        String region = (params.region() == null || params.region().isBlank()) ? null : params.region().trim();

        if (!fieldErrors.isEmpty()) {
            throw new BadRequestException("Validation failed", fieldErrors);
        }

        return new ValidatedReportInput(
                canonicalDays,
                dayOfMonth,
                timezone,
                canonicalRecipients,
                new ReportParamsDto(lastDays, limit, region)
        );
    }

    public List<String> cleanEmails(List<String> recipients) {
        if (recipients == null) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String r : recipients) {
            if (r == null) continue;
            String trimmed = r.trim();
            if (!trimmed.isEmpty()) {
                unique.add(trimmed.toLowerCase(Locale.ROOT));
            }
        }
        return new ArrayList<>(unique);
    }

    public List<String> parseRecipientsCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
