package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.repository.SaleQueryRepository.ReportRow;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvReportRendererTest {

    private final CsvReportRenderer renderer = new CsvReportRenderer();

    @Test
    void headersMatchReportTypes() {
        assertThat(renderer.headerFor(ReportType.SALES_BY_REGION)).isEqualTo("region,order_count,total_amount\n");
        assertThat(renderer.headerFor(ReportType.SALES_BY_PRODUCT)).isEqualTo("product,order_count,total_amount\n");
        assertThat(renderer.headerFor(ReportType.TOP_CUSTOMERS)).isEqualTo("customer,order_count,total_amount\n");
    }

    @Test
    void escapesFormulaInjectionAndQuotesSpecialChars() {
        assertThat(renderer.escapeCsv("=CMD('calc')")).isEqualTo("'=CMD('calc')");
        assertThat(renderer.escapeCsv("+1+1")).isEqualTo("'+1+1");
        assertThat(renderer.escapeCsv("Acme, \"Global\"")).isEqualTo("\"Acme, \"\"Global\"\"\"");
        assertThat(renderer.escapeCsv(null)).isEmpty();
    }

    @Test
    void formatsRowAndBuildsEscapedHtmlSummary() {
        ReportRow row = new ReportRow("APAC <Main>", 12, new BigDecimal("1234.5"));
        assertThat(renderer.formatRow(row)).isEqualTo("APAC <Main>,12,1234.50\n");

        String html = renderer.buildHtmlSummary(
                "Q4 <Sales>",
                ReportType.SALES_BY_REGION,
                "Asia/Kolkata",
                Instant.parse("2026-01-10T03:30:00Z"),
                1,
                new BigDecimal("1234.50"),
                List.of(row)
        );
        assertThat(html).contains("Q4 &lt;Sales&gt;")
                .contains("APAC &lt;Main&gt;")
                .contains("$1234.50")
                .contains("IST");

        String emptyHtml = renderer.buildHtmlSummary(
                "Empty", ReportType.TOP_CUSTOMERS, "UTC",
                Instant.parse("2026-01-10T00:00:00Z"), 0, BigDecimal.ZERO, List.of());
        assertThat(emptyHtml).contains("No sales rows matched");
    }
}
