-- V1: Core schema for Project 05 — Scheduled Report (PostgreSQL 16)

CREATE TABLE app_user (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(80)  NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(120) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    timezone      VARCHAR(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sale (
    id       BIGSERIAL PRIMARY KEY,
    region   VARCHAR(60)    NOT NULL,
    product  VARCHAR(120)   NOT NULL,
    customer VARCHAR(150)   NOT NULL,
    amount   NUMERIC(14, 2) NOT NULL,
    sold_at  TIMESTAMPTZ    NOT NULL
);

CREATE INDEX idx_sale_sold_at
    ON sale (sold_at DESC);

CREATE INDEX idx_sale_sold_at_region
    ON sale (sold_at, region);

CREATE TABLE report_definition (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(150) NOT NULL,
    type             VARCHAR(40)  NOT NULL,
    params           TEXT         NOT NULL,
    cadence          VARCHAR(20)  NOT NULL,
    days             VARCHAR(64),
    day_of_month     SMALLINT,
    run_time         VARCHAR(5)   NOT NULL,
    timezone         VARCHAR(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    delivery         VARCHAR(20)  NOT NULL,
    recipients       TEXT,
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    next_run_at      TIMESTAMPTZ  NOT NULL,
    owner_id         VARCHAR(80)  NOT NULL,
    template_version INTEGER      NOT NULL DEFAULT 1,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_report_cadence CHECK (cadence IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    CONSTRAINT chk_report_type CHECK (type IN ('SALES_BY_REGION', 'SALES_BY_PRODUCT', 'TOP_CUSTOMERS')),
    CONSTRAINT chk_report_delivery CHECK (delivery IN ('EMAIL', 'STORE')),
    CONSTRAINT chk_report_dom CHECK (day_of_month IS NULL OR (day_of_month >= 1 AND day_of_month <= 28))
);

CREATE INDEX idx_report_def_due
    ON report_definition (active, next_run_at)
    WHERE active = TRUE;

CREATE INDEX idx_report_def_created_at
    ON report_definition (created_at DESC);

CREATE TABLE report_run (
    id                   BIGSERIAL PRIMARY KEY,
    report_id            BIGINT      NOT NULL REFERENCES report_definition (id) ON DELETE CASCADE,
    trigger_type         VARCHAR(20) NOT NULL,
    scheduled_for        TIMESTAMPTZ,
    status               VARCHAR(20) NOT NULL,
    row_count            INTEGER,
    file_key             VARCHAR(255),
    last_error           TEXT,
    attempt_count        INTEGER     NOT NULL DEFAULT 0,
    max_attempts         INTEGER     NOT NULL DEFAULT 3,
    params_snapshot      TEXT        NOT NULL,
    template_version     INTEGER     NOT NULL DEFAULT 1,
    report_type_snapshot VARCHAR(40) NOT NULL,
    report_name_snapshot VARCHAR(150) NOT NULL,
    delivery_snapshot    VARCHAR(20) NOT NULL,
    recipients_snapshot  TEXT,
    timezone_snapshot    VARCHAR(64) NOT NULL,
    file_uploaded_at     TIMESTAMPTZ,
    email_sent_at        TIMESTAMPTZ,
    in_dlq               BOOLEAN     NOT NULL DEFAULT FALSE,
    dlq_reason           TEXT,
    replayed_from_run_id BIGINT,
    started_at           TIMESTAMPTZ,
    finished_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_run_trigger CHECK (trigger_type IN ('SCHEDULED', 'MANUAL')),
    CONSTRAINT chk_run_status CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED'))
);

-- Multi-instance fencing: prevents duplicate scheduled runs for the same report & UTC slot
CREATE UNIQUE INDEX uq_report_run_scheduled
    ON report_run (report_id, scheduled_for)
    WHERE trigger_type = 'SCHEDULED';

CREATE INDEX idx_report_run_created_desc
    ON report_run (created_at DESC, id DESC);

CREATE INDEX idx_report_run_report_created
    ON report_run (report_id, created_at DESC);

CREATE INDEX idx_report_run_status_created
    ON report_run (status, created_at DESC);

CREATE INDEX idx_report_run_trigger_created
    ON report_run (trigger_type, created_at DESC);

CREATE INDEX idx_report_run_filter_combo
    ON report_run (report_id, trigger_type, status, created_at DESC);

CREATE INDEX idx_report_run_dlq
    ON report_run (created_at DESC)
    WHERE in_dlq = TRUE;

-- Transactional Outbox for reliable DB -> RabbitMQ publishing
CREATE TABLE outbox_event (
    id             BIGSERIAL PRIMARY KEY,
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id   BIGINT      NOT NULL,
    event_type     VARCHAR(60) NOT NULL,
    payload        TEXT        NOT NULL,
    status         VARCHAR(20) NOT NULL,
    attempts       INTEGER     NOT NULL DEFAULT 0,
    last_error     TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ,
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_pending
    ON outbox_event (created_at ASC)
    WHERE status = 'PENDING';
