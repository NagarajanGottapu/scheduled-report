package com.growfin.scheduledreport.service;

import com.growfin.scheduledreport.entity.ReportType;
import com.growfin.scheduledreport.repository.SaleQueryRepository.ReportRow;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class CsvReportRenderer {

    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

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

    public String buildHtmlSummary(
            String reportName,
            ReportType reportType,
            String timezone,
            Instant generatedAt,
            long totalRows,
            BigDecimal grandTotal,
            List<ReportRow> previewRows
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

        return """
                <!DOCTYPE html>
                <html>
                <body style="font-family:Inter,Arial,sans-serif;background:#f8fafc;padding:24px;color:#0f172a;">
                  <div style="max-width:640px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;overflow:hidden;">
                    <div style="background:#0f2942;color:#ffffff;padding:20px 24px;">
                      <h2 style="margin:0;font-size:20px;">%s</h2>
                      <p style="margin:6px 0 0;font-size:13px;color:#cbd5e1;">Type: %s · Generated: %s (%s)</p>
                    </div>
                    <div style="padding:20px 24px;">
                      <div style="display:flex;gap:16px;margin-bottom:16px;">
                        <div style="background:#f1f5f9;padding:12px 16px;border-radius:8px;">
                          <div style="font-size:12px;color:#64748b;">Rows</div>
                          <div style="font-size:20px;font-weight:700;">%d</div>
                        </div>
                        <div style="background:#ecfdf5;padding:12px 16px;border-radius:8px;">
                          <div style="font-size:12px;color:#047857;">Grand Total</div>
                          <div style="font-size:20px;font-weight:700;color:#065f46;">$%s</div>
                        </div>
                      </div>
                      <table style="width:100%%;border-collapse:collapse;font-size:14px;">
                        <thead>
                          <tr style="background:#f8fafc;text-align:left;">
                            <th style="padding:8px 12px;border-bottom:2px solid #cbd5e1;">Item</th>
                            <th style="padding:8px 12px;border-bottom:2px solid #cbd5e1;text-align:right;">Orders</th>
                            <th style="padding:8px 12px;border-bottom:2px solid #cbd5e1;text-align:right;">Revenue</th>
                          </tr>
                        </thead>
                        <tbody>%s</tbody>
                      </table>
                      <p style="margin:16px 0 0;font-size:12px;color:#64748b;">Full CSV output is attached to this email.</p>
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
                rowsHtml
        );
    }

    private String formatAmount(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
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
