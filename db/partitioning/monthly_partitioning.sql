-- Production Monthly RANGE Partitioning Blueprint (PostgreSQL 16)
-- Use this when `sale` grows past tens of millions of rows or `report_run` retention
-- policies require instant partition drops (DROP TABLE ... instead of slow VACUUM/DELETE).
--
-- IMPORTANT: Flyway V1 keeps non-partitioned tables for clean H2/local parity and
-- straightforward foreign keys. Apply this migration during a planned maintenance window
-- (or via dual-write backfill) when production volume warrants partitioning.

-- =====================================================================
-- 1. Partitioned `sale` table (RANGE by sold_at, monthly partitions)
-- =====================================================================
CREATE TABLE IF NOT EXISTS sale_partitioned (
    id          BIGINT GENERATED ALWAYS AS IDENTITY,
    region      VARCHAR(60)    NOT NULL,
    product     VARCHAR(120)   NOT NULL,
    customer    VARCHAR(150)   NOT NULL,
    amount      NUMERIC(14, 2) NOT NULL,
    sold_at     TIMESTAMPTZ    NOT NULL,
    PRIMARY KEY (id, sold_at)
) PARTITION BY RANGE (sold_at);

CREATE INDEX IF NOT EXISTS idx_sale_part_sold_at
    ON sale_partitioned (sold_at DESC);

CREATE INDEX IF NOT EXISTS idx_sale_part_sold_at_region
    ON sale_partitioned (sold_at, region);

-- Helper function to pre-create monthly partitions (run via pg_cron or scheduled GitHub Actions job)
CREATE OR REPLACE FUNCTION create_monthly_sale_partition(target_month DATE)
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    start_ts  TIMESTAMPTZ := date_trunc('month', target_month)::TIMESTAMPTZ;
    end_ts    TIMESTAMPTZ := (date_trunc('month', target_month) + INTERVAL '1 month')::TIMESTAMPTZ;
    part_name TEXT        := format('sale_%s', to_char(start_ts, 'YYYY_MM'));
BEGIN
    EXECUTE format(
        'CREATE TABLE IF NOT EXISTS %I PARTITION OF sale_partitioned FOR VALUES FROM (%L) TO (%L)',
        part_name, start_ts, end_ts
    );
END;
$$;

-- Example: pre-create 12 past + 3 upcoming monthly partitions
SELECT create_monthly_sale_partition((date_trunc('month', now()) + (n || ' months')::interval)::date)
FROM generate_series(-12, 3) AS n;

-- =====================================================================
-- 2. Partitioned `report_run` table (RANGE by created_at, monthly)
-- =====================================================================
-- NOTE: In PostgreSQL, UNIQUE constraints on partitioned tables MUST include
-- the partition key (`created_at`). When partitioning `report_run`, enforce
-- `(report_id, scheduled_for)` idempotency via either:
--   (a) a tiny unpartitioned `scheduled_slot_lock (report_id, scheduled_for PK)` table, OR
--   (b) partitioning by `created_at` with `scheduled_slot_lock` inside the same TX.
CREATE TABLE IF NOT EXISTS scheduled_slot_lock (
    report_id     BIGINT      NOT NULL,
    scheduled_for TIMESTAMPTZ NOT NULL,
    run_id        BIGINT      NOT NULL,
    PRIMARY KEY (report_id, scheduled_for)
);

CREATE TABLE IF NOT EXISTS report_run_partitioned (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY,
    report_id             BIGINT      NOT NULL,
    trigger_type          VARCHAR(20) NOT NULL,
    scheduled_for         TIMESTAMPTZ,
    status                VARCHAR(20) NOT NULL,
    row_count             INTEGER,
    file_key              VARCHAR(255),
    last_error            TEXT,
    attempt_count         INTEGER     NOT NULL DEFAULT 0,
    max_attempts          INTEGER     NOT NULL DEFAULT 3,
    params_snapshot       TEXT        NOT NULL,
    template_version      INTEGER     NOT NULL,
    report_type_snapshot  VARCHAR(40) NOT NULL,
    report_name_snapshot  VARCHAR(150) NOT NULL,
    delivery_snapshot     VARCHAR(20) NOT NULL,
    recipients_snapshot   TEXT,
    timezone_snapshot     VARCHAR(64) NOT NULL,
    file_uploaded_at      TIMESTAMPTZ,
    email_sent_at         TIMESTAMPTZ,
    in_dlq                BOOLEAN     NOT NULL DEFAULT FALSE,
    dlq_reason            TEXT,
    replayed_from_run_id  BIGINT,
    started_at            TIMESTAMPTZ,
    finished_at           TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

CREATE INDEX IF NOT EXISTS idx_run_part_filter_combo
    ON report_run_partitioned (report_id, trigger_type, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_run_part_dlq
    ON report_run_partitioned (created_at DESC)
    WHERE in_dlq = TRUE;

-- Retention example: detach & archive partitions older than 13 months in O(1) metadata time:
-- ALTER TABLE report_run_partitioned DETACH PARTITION report_run_2025_10 CONCURRENTLY;
