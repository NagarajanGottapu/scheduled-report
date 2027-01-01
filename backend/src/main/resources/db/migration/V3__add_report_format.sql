-- V3: Add selectable report output format (backward-compatible default 'CSV')

ALTER TABLE report_definition
    ADD COLUMN IF NOT EXISTS format VARCHAR(20) NOT NULL DEFAULT 'CSV';

ALTER TABLE report_definition
    ADD CONSTRAINT chk_report_format CHECK (format IN ('CSV', 'JSON', 'HTML_TABLE', 'SVG_CHART'));

ALTER TABLE report_run
    ADD COLUMN IF NOT EXISTS format_snapshot VARCHAR(20) NOT NULL DEFAULT 'CSV';
