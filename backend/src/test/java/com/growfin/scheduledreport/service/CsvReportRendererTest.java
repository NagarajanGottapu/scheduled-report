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
        assertThat(renderer.escapeCsv("-5")).isEqualTo("'-5");
        assertThat(renderer.escapeCsv("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(renderer.escapeCsv("\ttab")).isEqualTo("'\ttab");
        assertThat(renderer.escapeCsv("\rcr")).isEqualTo("\"'\\rcr\"".replace("\\r", "\r"));
        assertThat(renderer.escapeCsv("Acme, \"Global\"")).isEqualTo("\"Acme, \"\"Global\"\"\"");
        assertThat(renderer.escapeCsv("line1\nline2")).isEqualTo("\"line1\nline2\"");
        assertThat(renderer.escapeCsv("")).isEmpty();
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

    @Test
    void rendersJsonAndSvgChartFormats() {
        List<ReportRow> rows = List.of(
                new ReportRow("APAC", 10, new BigDecimal("5000.00")),
                new ReportRow("EMEA", 6, new BigDecimal("2500.00"))
        );
        String json = renderer.buildJsonReport(
                "Regional JSON", ReportType.SALES_BY_REGION, "UTC",
                Instant.parse("2026-01-10T00:00:00Z"), 2, new BigDecimal("7500.00"), rows);
        assertThat(json).contains("\"reportName\" : \"Regional JSON\"").contains("\"totalAmount\" : \"5000.00\"");

        String svg = renderer.buildSvgBarChart(
                "Regional Chart", ReportType.SALES_BY_REGION, "Asia/Kolkata",
                Instant.parse("2026-01-10T03:30:00Z"), new BigDecimal("7500.00"), rows);
        assertThat(svg).contains("<svg").contains("Regional Chart").contains("APAC").contains("Total: $7500.00");

        String htmlWithChart = renderer.buildHtmlSummary(
                "With Chart", ReportType.SALES_BY_REGION, "Asia/Kolkata",
                Instant.parse("2026-01-10T03:30:00Z"), 2, new BigDecimal("7500.00"), rows, svg);
        assertThat(htmlWithChart).contains("<svg");

        // Cover empty SVG, zero/null amounts, and >22-char label truncation
        String emptySvg = renderer.buildSvgBarChart(
                "Empty Chart", ReportType.SALES_BY_PRODUCT, "",
                Instant.parse("2026-01-10T00:00:00Z"), null, List.of());
        assertThat(emptySvg).contains("No sales rows matched");

        String longLabelSvg = renderer.buildSvgBarChart(
                "Long", ReportType.TOP_CUSTOMERS, "UTC",
                Instant.parse("2026-01-10T00:00:00Z"), BigDecimal.ZERO,
                List.of(new ReportRow("VeryLongCustomerNameExceedingTwentyTwoChars", 1, BigDecimal.ZERO)));
        assertThat(longLabelSvg).contains("…");

        String nullDimJson = renderer.buildJsonReport(
                "Null Dim", ReportType.SALES_BY_REGION, "UTC",
                Instant.parse("2026-01-10T00:00:00Z"), 1, null,
                List.of(new ReportRow(null, 1, null)));
        assertThat(nullDimJson).contains("\"label\" : \"\"").contains("\"grandTotal\" : \"0.00\"");
    }
}
