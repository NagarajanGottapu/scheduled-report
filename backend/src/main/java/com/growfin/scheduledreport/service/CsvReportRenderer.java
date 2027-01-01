package com.growfin.scheduledreport.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.repository.SaleQueryRepository.ReportRow;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CsvReportRenderer {

    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");
    private final ObjectMapper objectMapper = new ObjectMapper();

    public String headerFor(ReportType type) {
        String label = switch (type) {
            case SALES_BY_REGION -> "region";
            case SALES_BY_PRODUCT -> "product";
            case TOP_CUSTOMERS -> "customer";
        };
        return label + ",order_count,total_amount\n";
    }

    public String formatRow(ReportRow row) {
        return escapeCsv(row.dimension()) + "," + row.orderCount() + "," + formatAmount(row.totalAmount()) + "\n";
    }

    /**
     * Guards against CSV formula injection (Excel/Sheets evaluating =, +, -, @, tab, CR)
     * and applies RFC 4180 quoting.
     */
    public String escapeCsv(String raw) {
        if (raw == null) {
            return "";
        }
        String safe = raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                safe = "'" + safe;
            }
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    public String buildJsonReport(
            String reportName,
            ReportType reportType,
            String timezone,
            Instant generatedAt,
            long totalRows,
            BigDecimal grandTotal,
            List<ReportRow> rows
    ) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("reportName", reportName);
            payload.put("reportType", reportType.name());
            payload.put("timezone", timezone);
            payload.put("generatedAtUtc", generatedAt.toString());
            payload.put("rowCount", totalRows);
            payload.put("grandTotal", formatAmount(grandTotal));
            payload.put("rows", rows.stream().map(r -> Map.of(
                    "label", r.dimension() == null ? "" : r.dimension(),
                    "orderCount", r.orderCount(),
                    "totalAmount", formatAmount(r.totalAmount())
            )).toList());
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to render JSON report", ex);
        }
    }

    public String buildSvgBarChart(
            String reportName,
            ReportType reportType,
            String timezone,
            Instant generatedAt,
            BigDecimal grandTotal,
            List<ReportRow> rows
    ) {
        ZoneId zone = ZoneId.of(timezone == null || timezone.isBlank() ? "UTC" : timezone);
        String localStamp = generatedAt.atZone(zone).format(DISPLAY_FMT);
        List<ReportRow> top = rows.size() > 15 ? rows.subList(0, 15) : rows;

        int width = 760;
        int rowHeight = 40;
        int headerHeight = 96;
        int footerHeight = 36;
        int height = Math.max(220, headerHeight + (Math.max(1, top.size()) * rowHeight) + footerHeight);
        int barStartX = 200;
        int maxBarWidth = 420;

        BigDecimal maxVal = top.stream()
                .map(r -> r.totalAmount() == null ? BigDecimal.ZERO : r.totalAmount())
                .max(BigDecimal::compareTo)
                .orElse(BigDecimal.ONE);
        if (maxVal.compareTo(BigDecimal.ZERO) <= 0) {
            maxVal = BigDecimal.ONE;
        }

        StringBuilder bars = new StringBuilder();
        if (top.isEmpty()) {
            bars.append("<text x=\"380\" y=\"145\" text-anchor=\"middle\" font-size=\"14\" fill=\"#64748b\">")
                    .append("No sales rows matched the selected period.</text>");
        } else {
            for (int i = 0; i < top.size(); i++) {
                ReportRow r = top.get(i);
                int y = headerHeight + (i * rowHeight);
                BigDecimal val = r.totalAmount() == null ? BigDecimal.ZERO : r.totalAmount();
                int barWidth = Math.max(4, val.multiply(BigDecimal.valueOf(maxBarWidth))
                        .divide(maxVal, 0, RoundingMode.HALF_UP).intValue());
                String label = r.dimension() == null ? "" : r.dimension();
                if (label.length() > 22) label = label.substring(0, 21) + "…";

                bars.append("<text x=\"").append(barStartX - 12).append("\" y=\"").append(y + 20)
                        .append("\" text-anchor=\"end\" font-size=\"13\" font-weight=\"600\" fill=\"#1e293b\">")
                        .append(escapeHtml(label)).append("</text>")
                        .append("<rect x=\"").append(barStartX).append("\" y=\"").append(y + 6)
                        .append("\" width=\"").append(maxBarWidth).append("\" height=\"22\" rx=\"6\" fill=\"#f1f5f9\"/>")
                        .append("<rect x=\"").append(barStartX).append("\" y=\"").append(y + 6)
                        .append("\" width=\"").append(barWidth).append("\" height=\"22\" rx=\"6\" fill=\"url(#barGrad)\"/>")
                        .append("<text x=\"").append(barStartX + maxBarWidth + 12).append("\" y=\"").append(y + 21)
                        .append("\" font-size=\"12\" font-weight=\"700\" fill=\"#0f2942\">$")
                        .append(formatAmount(val)).append(" (").append(r.orderCount()).append(")</text>");
            }
        }

        return """
                <svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d" font-family="Inter,Arial,sans-serif">
                  <defs>
                    <linearGradient id="hdrGrad" x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0%%" stop-color="#0b223d"/>
                      <stop offset="100%%" stop-color="#123257"/>
                    </linearGradient>
                    <linearGradient id="barGrad" x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0%%" stop-color="#0d9488"/>
                      <stop offset="100%%" stop-color="#0284c7"/>
                    </linearGradient>
                  </defs>
                  <rect width="%d" height="%d" rx="14" fill="#ffffff" stroke="#e2e8f0" stroke-width="1.5"/>
                  <rect width="%d" height="72" rx="14" fill="url(#hdrGrad)"/>
                  <rect y="52" width="%d" height="20" fill="url(#hdrGrad)"/>
                  <text x="24" y="34" font-size="19" font-weight="700" fill="#ffffff">%s</text>
                  <text x="24" y="56" font-size="12" fill="#cbd5e1">%s · %s</text>
                  <text x="%d" y="42" text-anchor="end" font-size="16" font-weight="700" fill="#5eead4">Total: $%s</text>
                  %s
                  <text x="24" y="%d" font-size="11" fill="#94a3b8">Generated by Growfin Scheduled Report · Values in USD (orders in parentheses)</text>
                </svg>
                """.formatted(
                width, height, width, height,
                width, height, width, width,
                escapeHtml(reportName),
                reportType.name(), escapeHtml(localStamp),
                width - 24, formatAmount(grandTotal),
                bars,
                height - 14
        );
    }

    public String buildHtmlSummary(
            String reportName,
            ReportType reportType,
            String timezone,
            Instant generatedAt,
            long totalRows,
            BigDecimal grandTotal,
            List<ReportRow> previewRows
    ) {
        return buildHtmlSummary(reportName, reportType, timezone, generatedAt, totalRows, grandTotal, previewRows, null);
    }

    public String buildHtmlSummary(
            String reportName,
            ReportType reportType,
            String timezone,
            Instant generatedAt,
            long totalRows,
            BigDecimal grandTotal,
            List<ReportRow> previewRows,
            String inlineSvgChart
    ) {
        ZoneId zone = ZoneId.of(timezone == null || timezone.isBlank() ? "UTC" : timezone);
        String localStamp = generatedAt.atZone(zone).format(DISPLAY_FMT);
        String utcStamp = generatedAt.atZone(ZoneId.of("UTC")).format(DISPLAY_FMT);

        StringBuilder rowsHtml = new StringBuilder();
        for (ReportRow r : previewRows) {
            rowsHtml.append("<tr>")
                    .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;\">")
                    .append(escapeHtml(r.dimension())).append("</td>")
                    .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;text-align:right;\">")
                    .append(r.orderCount()).append("</td>")
                    .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;text-align:right;font-weight:600;\">")
                    .append("$").append(formatAmount(r.totalAmount())).append("</td>")
                    .append("</tr>");
        }
        if (previewRows.isEmpty()) {
            rowsHtml.append("<tr><td colspan=\"3\" style=\"padding:12px;text-align:center;color:#64748b;\">")
                    .append("No sales rows matched the selected period.</td></tr>");
        }

        String chartSection = (inlineSvgChart == null || inlineSvgChart.isBlank())
                ? ""
                : "<div style=\"margin-bottom:18px;overflow-x:auto;\">" + inlineSvgChart + "</div>";

        return """
                <!DOCTYPE html>
                <html>
                <body style="font-family:Inter,Arial,sans-serif;background:#f4f7fb;padding:24px;color:#0f172a;margin:0;">
                  <div style="max-width:720px;margin:0 auto;background:#ffffff;border:1px solid #dbe4ef;border-radius:14px;overflow:hidden;box-shadow:0 6px 20px rgba(11,34,61,0.06);">
                    <div style="background:linear-gradient(135deg,#0b223d,#123257);color:#ffffff;padding:22px 26px;">
                      <h2 style="margin:0;font-size:20px;">%s</h2>
                      <p style="margin:6px 0 0;font-size:13px;color:#cbd5e1;">Type: %s · Generated: %s (%s)</p>
                    </div>
                    <div style="padding:22px 26px;">
                      <div style="display:flex;gap:16px;margin-bottom:18px;flex-wrap:wrap;">
                        <div style="background:#f1f5f9;padding:12px 18px;border-radius:10px;min-width:120px;">
                          <div style="font-size:11px;text-transform:uppercase;color:#64748b;font-weight:700;">Rows</div>
                          <div style="font-size:22px;font-weight:800;color:#0b223d;">%d</div>
                        </div>
                        <div style="background:#ecfdf5;padding:12px 18px;border-radius:10px;min-width:160px;">
                          <div style="font-size:11px;text-transform:uppercase;color:#047857;font-weight:700;">Grand Total</div>
                          <div style="font-size:22px;font-weight:800;color:#065f46;">$%s</div>
                        </div>
                      </div>
                      %s
                      <table style="width:100%%;border-collapse:collapse;font-size:14px;">
                        <thead>
                          <tr style="background:#f8fafc;text-align:left;">
                            <th style="padding:9px 12px;border-bottom:2px solid #cbd5e1;">Item</th>
                            <th style="padding:9px 12px;border-bottom:2px solid #cbd5e1;text-align:right;">Orders</th>
                            <th style="padding:9px 12px;border-bottom:2px solid #cbd5e1;text-align:right;">Revenue</th>
                          </tr>
                        </thead>
                        <tbody>%s</tbody>
                      </table>
                      <p style="margin:18px 0 0;font-size:12px;color:#64748b;">Full report artifact is attached to this email.</p>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                escapeHtml(reportName),
                reportType.name(),
                escapeHtml(localStamp),
                escapeHtml(utcStamp),
                totalRows,
                formatAmount(grandTotal),
                chartSection,
                rowsHtml
        );
    }

    private String formatAmount(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
