package com.growfin.scheduledreport.entity;

public enum ReportFormat {
    CSV(".csv", "text/csv; charset=UTF-8"),
    JSON(".json", "application/json; charset=UTF-8"),
    HTML_TABLE(".html", "text/html; charset=UTF-8"),
    SVG_CHART(".svg", "image/svg+xml; charset=UTF-8");

    private final String extension;
    private final String contentType;

    ReportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String getExtension() {
        return extension;
    }

    public String getContentType() {
        return contentType;
    }
}
