package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.dto.ReportParamsDto;
import com.growfin.scheduledreport.dto.ReportRequest;
import com.growfin.scheduledreport.entity.DeliveryType;
import com.growfin.scheduledreport.entity.ReportCadence;
import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class ReportValidationServiceTest {

    private final ReportValidationService service = new ReportValidationService(new ScheduleCalculator());

    @Test
    void validWeeklyEmailRequestPassesAndNormalizesFields() {
        ReportRequest req = new ReportRequest(
                "Weekly Revenue",
                ReportType.SALES_BY_REGION,
                new ReportParamsDto(7, 50, " APAC "),
                ReportCadence.WEEKLY,
                List.of("fri", "MON"),
                null,
                "09:00",
                "Asia/Kolkata",
                DeliveryType.EMAIL,
                List.of("Lead@Example.com", "lead@example.com", "ops@example.com"),
                true
        );

        var validated = service.validate(req);
        assertThat(validated.canonicalDaysCsv()).isEqualTo("MON,FRI");
        assertThat(validated.canonicalRecipientsCsv()).isEqualTo("lead@example.com,ops@example.com");
        assertThat(validated.timezone()).isEqualTo("Asia/Kolkata");
        assertThat(validated.normalizedParams().region()).isEqualTo("APAC");
    }

    @Test
    void emailDeliveryRequiresValidRecipients() {
        ReportRequest empty = new ReportRequest(
                "Bad Email", ReportType.SALES_BY_REGION, null, ReportCadence.DAILY,
                null, null, "09:00", "UTC", DeliveryType.EMAIL, List.of(), true);

        assertThatThrownBy(() -> service.validate(empty))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getFieldErrors()).containsKey("recipients"));

        ReportRequest invalid = new ReportRequest(
                "Bad Email", ReportType.SALES_BY_REGION, null, ReportCadence.DAILY,
                null, null, "09:00", "UTC", DeliveryType.EMAIL, List.of("not-an-email"), true);

        assertThatThrownBy(() -> service.validate(invalid))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> assertThat(((BadRequestException) ex).getFieldErrors().get("recipients"))
                        .contains("not-an-email"));
    }

    @Test
    void monthlyRequiresDayBetween1And28AndValidParams() {
        ReportRequest bad = new ReportRequest(
                "Monthly", ReportType.TOP_CUSTOMERS, new ReportParamsDto(400, 0, null),
                ReportCadence.MONTHLY, null, 31, "24:99", "Bad/Zone",
                DeliveryType.STORE, null, true);

        assertThatThrownBy(() -> service.validate(bad))
                .isInstanceOf(BadRequestException.class)
                .satisfies(ex -> {
                    var errors = ((BadRequestException) ex).getFieldErrors();
                    assertThat(errors).containsKeys("dayOfMonth", "runTime", "timezone", "params.lastDays", "params.limit");
                });
    }

    @Test
    void parseRecipientsCsvHandlesBlankAndValid() {
        assertThat(service.parseRecipientsCsv(null)).isEmpty();
        assertThat(service.parseRecipientsCsv(" a@b.com , c@d.com ")).containsExactly("a@b.com", "c@d.com");
    }
}
