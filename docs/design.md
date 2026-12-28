# Design Document — Project 05: Scheduled Report

> Growfin Intern Capstone · Solo Full-Stack (Spring Boot + React) · Author: Nagarajan Gottapu

---

## 1. Overview & Production Context

Users schedule recurring sales reports (`SALES_BY_REGION`, `SALES_BY_PRODUCT`, `TOP_CUSTOMERS`) on a `DAILY`, `WEEKLY`, or `MONTHLY` cadence in their own local timezone (`Asia/Kolkata`, `Europe/London`, `America/New_York`, or any valid IANA zone). Reports run automatically on schedule or on demand (**Run now**), render a CSV (plus HTML summary for emails), and deliver via email (**Mailpit**) or object storage (**MinIO** / local disk).

**Production Constraints (Source of Truth):**
- **2+ backend instances** running concurrently behind a load balancer.
- Users across **India (IST, UTC+5:30, no DST)**, **UK (GMT/BST, DST)**, and **US Eastern (EST/EDT, DST)**.
- **200,000+ `sale` rows** and **100,000+ `report_run` rows** over the past year; history filters and scheduler polling must stay fast.
- Bounded memory during CSV generation/upload.
- Resilient to transient failures (SMTP timeouts, MinIO 503s, broker disconnects) with retry, backoff, dead-letter queue (DLQ), and UI replay.

---

## 2. Repository Layout

```text
.
├── backend/                     # Spring Boot 3.4.5 (Java 21) REST API + scheduler + worker
│   ├── pom.xml                  # Maven, Flyway, Security/JWT, AMQP, Mail, MinIO, JaCoCo, PITest
│   └── src/
│       ├── main/java/com/growfin/scheduledreport/
│       │   ├── config/          # Security, RabbitMQ, Scheduler, Storage/Mail, Properties
│       │   ├── security/        # JWT generation/validation, filter, principal
│       │   ├── controller/      # Auth, Report, Run, DLQ (DTOs only)
│       │   ├── dto/             # Validated request/response records
│       │   ├── entity/          # JPA entities & enums (never serialized directly)
│       │   ├── exception/       # GlobalExceptionHandler (400/401/403/404/409/500 JSON)
│       │   ├── repository/      # Spring Data JPA + streaming JDBC query repository
│       │   ├── integration/     # EmailProvider & ReportStorageProvider + adapters/mocks
│       │   ├── service/         # ScheduleCalculator, ReportService, Execution, Scheduler, Outbox, DLQ
│       │   └── messaging/       # Publisher strategy (Outbox vs Direct) & RabbitMQ consumer
│       └── main/resources/
│           ├── application*.yml # base, dev, staging, prod profiles
│           └── db/migration/    # Flyway V1 schema, V2 sample reports
├── frontend/                    # React 18 + TypeScript + Vite SPA
│   ├── e2e/                     # Deterministic Playwright tests (no fixed sleeps)
│   └── src/
│       ├── api/client.ts        # Single API module
│       ├── components/          # Shared layout, badges, loading/error/empty states
│       └── pages/               # Login, Dashboard, ReportEditor, RunNow, RunHistory (+ DLQ tab)
├── db/partitioning/             # Production monthly RANGE partitioning DDL & notes
├── scripts/                     # Repeatable seed script (200k+ sales, 100k+ runs)
├── loadtest/                    # k6 load test with p95 latency thresholds
├── monitoring/                  # Prometheus config & Grafana dashboard JSON
├── nginx/                       # Load balancer config for 2-instance demo profile
├── docs/                        # design.md & aws-deployment-rollback.md
├── docker-compose.yml           # Full local stack (+ lb & monitoring profiles)
├── .github/workflows/ci.yml     # GitHub Actions CI (build, test, JaCoCo, PITest, E2E)
├── AI_LOG.md                    # 3–5 real AI mistakes caught & fixed
└── README.md                    # Fresh-clone run instructions
```

---

## 3. Component Architecture

```mermaid
flowchart LR
    User["User Browser<br/>(Desktop / Mobile)"]
    UI["React SPA<br/>(single API module)"]
    LB["Load Balancer<br/>(Nginx / AWS ALB)"]

    subgraph AppCluster["Spring Boot Cluster (2+ stateless instances)"]
        API["REST Controllers<br/>(JWT Auth, DTOs)"]
        Sched["Scheduler Loop<br/>(FOR UPDATE SKIP LOCKED)"]
        OutboxRelay["Outbox Relay<br/>(feature-flagged)"]
        Worker["Report Job Consumer<br/>(Idempotent Worker)"]
    end

    PG[("PostgreSQL 16<br/>sale, report_definition,<br/>report_run, outbox_event")]
    MQ["RabbitMQ<br/>main / retry (TTL) / dlq"]
    Mail["Mailpit (SMTP)<br/>via EmailProvider"]
    MinIO["MinIO (S3)<br/>via ReportStorageProvider"]
    Prom["Prometheus + Grafana<br/>(Actuator Metrics)"]

    User --> UI --> LB --> API
    API --> PG
    Sched --> PG
    OutboxRelay --> PG
    OutboxRelay --> MQ
    API -. "direct mode (outbox=false)" .-> MQ
    MQ --> Worker
    Worker --> PG
    Worker --> Mail
    Worker --> MinIO
    API -->|"download stream"| MinIO
    AppCluster -. "/actuator/prometheus" .-> Prom
```

**Design Patterns Used:**
- **Layered Architecture (Controller → Service → Repository)** with strict DTO boundaries (entities never leak to JSON).
- **Strategy / Adapter** for `EmailProvider` (SMTP/Mailpit vs Mock) and `ReportStorageProvider` (MinIO vs LocalDisk vs InMemory).
- **Template Method** via `AbstractReportQueryBuilder` / strategy selection for `SALES_BY_REGION`, `SALES_BY_PRODUCT`, and `TOP_CUSTOMERS`.
- **Transactional Outbox** (`ReportJobPublisher` switching between `OutboxReportJobPublisher` and `DirectRabbitPublisher` via `app.outbox.enabled`).
- **Command / Producer–Consumer** using `ReportRunMessage` on RabbitMQ.

---

## 4. End-to-End Request Trace (`POST /api/reports/{id}/run` → `DONE`)

```mermaid
sequenceDiagram
    autonumber
    actor Manager
    participant UI as React UI
    participant API as Backend Instance A
    participant DB as PostgreSQL
    participant Relay as Outbox Relay
    participant MQ as RabbitMQ
    participant Worker as Backend Instance B
    participant Store as MinIO / Mailpit

    Manager->>UI: Click "Run now" on report #12
    UI->>API: POST /api/reports/12/run (Bearer JWT)
    API->>DB: Verify report #12 exists (404 if missing; allowed if active=false)
    API->>DB: TX BEGIN: INSERT report_run(status=QUEUED, trigger=MANUAL,<br/>params_snapshot, template_version) + INSERT outbox_event(PENDING)
    API->>DB: TX COMMIT
    API-->>UI: 202 Accepted { runId: 501, status: "QUEUED", ... }

    loop Every 2s (until terminal state)
        UI->>API: GET /api/runs/501
        API-->>UI: 200 { status: "QUEUED" | "RUNNING" | "DONE" | "FAILED" }
    end

    Relay->>DB: SELECT outbox_event WHERE status=PENDING FOR UPDATE SKIP LOCKED
    Relay->>MQ: Publish ReportRunMessage(runId=501)
    Relay->>DB: UPDATE outbox_event SET status=PUBLISHED

    MQ->>Worker: Deliver message (manual ACK)
    Worker->>DB: Atomic claim: UPDATE report_run SET status=RUNNING, started_at=now()<br/>WHERE id=501 AND status='QUEUED' (skip if DONE)
    Worker->>DB: Stream query against `sale` using immutable params_snapshot
    Worker->>Store: Stream CSV upload to MinIO (multipart / bounded memory)
    opt delivery == EMAIL
        Worker->>Store: Send HTML summary + CSV attachment via Mailpit SMTP
    end
    Worker->>DB: UPDATE report_run SET status=DONE, row_count=N,<br/>file_key=key, finished_at=now()
    Worker-->>MQ: basicAck

    UI->>API: GET /api/runs/501/download
    API->>Store: Open object stream for file_key
    API-->>UI: 200 text/csv (Content-Disposition: attachment)
```

---

## 5. Database Schema & Index Rationale

All migrations live in `backend/src/main/resources/db/migration/` (Flyway).

### 5.1 Tables & Columns

#### `app_user`
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL PK` | Surrogate key |
| `username` | `VARCHAR(80) UNIQUE NOT NULL` | Login identifier |
| `password_hash` | `VARCHAR(255) NOT NULL` | BCrypt hash |
| `display_name` | `VARCHAR(120) NOT NULL` | UI display name |
| `role` | `VARCHAR(20) NOT NULL` | `ADMIN`, `MANAGER`, `VIEWER` |
| `timezone` | `VARCHAR(64) NOT NULL` | Default user IANA zone |
| `created_at` | `TIMESTAMPTZ NOT NULL` | Creation timestamp (UTC) |

#### `sale` (reported source data — 200,000+ rows seeded)
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL PK` | Surrogate key |
| `region` | `VARCHAR(60) NOT NULL` | e.g., `APAC`, `EMEA`, `NA`, `LATAM` |
| `product` | `VARCHAR(120) NOT NULL` | Product SKU / name |
| `customer` | `VARCHAR(150) NOT NULL` | Account name |
| `amount` | `NUMERIC(14,2) NOT NULL` | Exact monetary precision |
| `sold_at` | `TIMESTAMPTZ NOT NULL` | Sale timestamp (UTC) |

#### `report_definition`
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL PK` | Surrogate key |
| `name` | `VARCHAR(150) NOT NULL` | Human-readable title |
| `type` | `VARCHAR(40) NOT NULL` | `SALES_BY_REGION`, `SALES_BY_PRODUCT`, `TOP_CUSTOMERS` |
| `params` | `TEXT NOT NULL` | JSON parameters (`lastDays`, `limit`, `region`) |
| `cadence` | `VARCHAR(20) NOT NULL` | `DAILY`, `WEEKLY`, `MONTHLY` |
| `days` | `VARCHAR(64)` | Comma-separated ISO days for `WEEKLY` (e.g., `MON,WED,FRI`) |
| `day_of_month` | `SMALLINT` | `1..28` for `MONTHLY` (avoids Feb 29–31 ambiguity) |
| `run_time` | `VARCHAR(5) NOT NULL` | Local wall-clock `HH:mm` |
| `timezone` | `VARCHAR(64) NOT NULL` | **Added to spec:** IANA zone (`Asia/Kolkata`, `Europe/London`, `America/New_York`) |
| `delivery` | `VARCHAR(20) NOT NULL` | `EMAIL`, `STORE` |
| `recipients` | `TEXT` | Comma-separated validated email list when `delivery = EMAIL` |
| `active` | `BOOLEAN NOT NULL DEFAULT TRUE` | `false` pauses schedule, still allows manual Run now |
| `next_run_at` | `TIMESTAMPTZ NOT NULL` | Precomputed next UTC execution instant (DST-aware) |
| `owner_id` | `VARCHAR(80) NOT NULL` | Owner username / ID |
| `template_version` | `INTEGER NOT NULL DEFAULT 1` | **Added to spec:** Incremented on definition updates for auditability |
| `created_at` / `updated_at` | `TIMESTAMPTZ NOT NULL` | Audit timestamps |

#### `report_run` (history — 100,000+ rows seeded)
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL PK` | Surrogate key |
| `report_id` | `BIGINT NOT NULL FK` | References `report_definition(id) ON DELETE CASCADE` |
| `trigger_type` | `VARCHAR(20) NOT NULL` | `SCHEDULED`, `MANUAL` (column avoids SQL keyword `trigger`; JSON field is `trigger`) |
| `scheduled_for` | `TIMESTAMPTZ` | Intended UTC fire slot (set for `SCHEDULED`, `NULL` for `MANUAL`) |
| `status` | `VARCHAR(20) NOT NULL` | `QUEUED`, `RUNNING`, `DONE`, `FAILED` |
| `row_count` | `INTEGER` | Rows written to CSV |
| `file_key` | `VARCHAR(255)` | Storage object key in MinIO / local disk |
| `last_error` | `TEXT` | Most recent sanitized error message (never stack trace) |
| `attempt_count` | `INTEGER NOT NULL DEFAULT 0` | Number of worker attempts executed |
| `max_attempts` | `INTEGER NOT NULL DEFAULT 3` | Retry cap before `FAILED` + DLQ |
| `params_snapshot` | `TEXT NOT NULL` | **Added (upgrade):** Immutable copy of report params JSON at trigger time |
| `template_version` | `INTEGER NOT NULL` | **Added (upgrade):** Version of `report_definition` at trigger time |
| `report_type_snapshot` | `VARCHAR(40) NOT NULL` | Immutable report type snapshot |
| `report_name_snapshot` | `VARCHAR(150) NOT NULL` | Immutable report name snapshot |
| `delivery_snapshot` | `VARCHAR(20) NOT NULL` | Delivery mode snapshot (`EMAIL` / `STORE`) |
| `recipients_snapshot` | `TEXT` | Recipients snapshot at trigger time |
| `timezone_snapshot` | `VARCHAR(64) NOT NULL` | Timezone snapshot for formatting email/CSV metadata |
| `file_uploaded_at` | `TIMESTAMPTZ` | Tracks completed storage upload to make email-only retries safe |
| `email_sent_at` | `TIMESTAMPTZ` | Tracks completed email send to prevent duplicate emails on retry |
| `in_dlq` | `BOOLEAN NOT NULL DEFAULT FALSE` | **Added (stretch):** Marks runs awaiting DLQ replay |
| `dlq_reason` | `TEXT` | Reason routed to DLQ |
| `replayed_from_run_id` | `BIGINT` | Lineage when a failed run is replayed from UI |
| `started_at` / `finished_at` | `TIMESTAMPTZ` | Worker execution boundaries |
| `created_at` / `updated_at` | `TIMESTAMPTZ NOT NULL` | Audit timestamps |

#### `outbox_event` (transactional outbox — extreme production upgrade)
| Column | Type | Notes |
|---|---|---|
| `id` | `BIGSERIAL PK` | Surrogate key |
| `aggregate_type` | `VARCHAR(50) NOT NULL` | `REPORT_RUN` |
| `aggregate_id` | `BIGINT NOT NULL` | `report_run.id` |
| `event_type` | `VARCHAR(60) NOT NULL` | `REPORT_RUN_REQUESTED` |
| `payload` | `TEXT NOT NULL` | Serialized `ReportRunMessage` JSON |
| `status` | `VARCHAR(20) NOT NULL` | `PENDING`, `PUBLISHED`, `FAILED` |
| `attempts` | `INTEGER NOT NULL DEFAULT 0` | Relay publish attempts |
| `last_error` | `TEXT` | Publish error if broker unavailable |
| `created_at` / `published_at` | `TIMESTAMPTZ` | Audit timestamps |

### 5.2 Extensions Beyond Spec Starting Schema
1. **`report_definition.timezone`** — required so India/UK/US users schedule in local time while DB stores UTC.
2. **`report_definition.template_version` + `report_run.*_snapshot`** — ensures historical runs remain reproducible and immutable even after a manager edits the report definition.
3. **`report_run.file_uploaded_at` / `email_sent_at`** — makes retries idempotent per side effect (if storage succeeds and SMTP times out, retry skips re-uploading and only retries SMTP).
4. **`report_run.in_dlq` / `dlq_reason` / `replayed_from_run_id`** — supports DLQ visibility and safe replay from the UI.
5. **`outbox_event`** — eliminates dual-write inconsistency between PostgreSQL and RabbitMQ.
6. **`app_user`** — backs JWT authentication and RBAC (`ADMIN`, `MANAGER`, `VIEWER`).

### 5.3 Index Strategy & Rationale
| Table | Index | Why |
|---|---|---|
| `sale` | `idx_sale_sold_at (sold_at DESC)` | Every report filters by `sold_at >= now() - lastDays`. |
| `sale` | `idx_sale_sold_at_region (sold_at, region)` | Covers `SALES_BY_REGION` and optional `region` filter without table scan bloat. |
| `report_definition` | `idx_report_def_due (active, next_run_at) WHERE active = TRUE` | Partial index keeps scheduler polling sub-millisecond even with thousands of paused reports. |
| `report_definition` | `idx_report_def_created_at (created_at DESC)` | Fast newest-first pagination on `GET /api/reports`. |
| `report_run` | `uq_report_run_scheduled (report_id, scheduled_for) WHERE trigger_type = 'SCHEDULED'` | **Multi-instance fencing:** Guarantees at most one scheduled run per `(report, scheduled_for)` slot regardless of node races. |
| `report_run` | `idx_report_run_created_desc (created_at DESC, id DESC)` | Fast default newest-first pagination over 100k+ rows. |
| `report_run` | `idx_report_run_report_created (report_id, created_at DESC)` | Filter by report + date range + newest-first sort. |
| `report_run` | `idx_report_run_status_created (status, created_at DESC)` | Filter by status (`FAILED` highlight, `QUEUED` monitor). |
| `report_run` | `idx_report_run_trigger_created (trigger_type, created_at DESC)` | Filter by `MANUAL` vs `SCHEDULED`. |
| `report_run` | `idx_report_run_filter_combo (report_id, trigger_type, status, created_at DESC)` | Serves combined filter queries directly without expensive sorts on 100k+ rows. |
| `report_run` | `idx_report_run_dlq (created_at DESC) WHERE in_dlq = TRUE` | Tiny partial index for instant DLQ replay list queries. |
| `outbox_event` | `idx_outbox_pending (created_at ASC) WHERE status = 'PENDING'` | Keeps outbox relay poll O(pending) instead of scanning historical published events. |

---

## 6. API Contracts

**Authentication:** All endpoints require `Authorization: Bearer <jwt>` except:
- `GET /actuator/health` (per spec)
- `POST /api/auth/login` (added so the UI and API clients can obtain JWTs — documented as a spec delta)
- `GET /actuator/prometheus` (restricted via network in prod, exposed locally for Prometheus scrape)

**Standard Error Payload (Global Exception Handler — never stack traces):**
```json
{
  "timestamp": "2026-12-28T07:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/reports",
  "fieldErrors": {
    "days": "Weekly cadence requires at least one day",
    "recipients": "Valid email addresses are required when delivery is EMAIL"
  }
}
```

| Method | Path | Success | Key Error Codes | Description |
|---|---|---|---|---|
| `POST` | `/api/auth/login` | `200` | `400`, `401` | Authenticates user, returns `{ token, expiresInSeconds, user }` |
| `GET` | `/api/auth/me` | `200` | `401` | Current authenticated user profile |
| `GET` | `/api/reports?page=0&size=20` | `200` | `401` | Paginated list of reports (newest first), includes `lastRun` summary |
| `POST` | `/api/reports` | `201` | `400`, `401`, `403` | Create report; validates cadence, `HH:mm`, IANA timezone, email recipients |
| `GET` | `/api/reports/{id}` | `200` | `401`, `404` | Read single report definition |
| `PUT` | `/api/reports/{id}` | `200` | `400`, `401`, `403`, `404` | Update report; recomputes `nextRunAt`, increments `templateVersion` |
| `DELETE` | `/api/reports/{id}` | `204` | `401`, `403`, `404` | Delete report definition (cascades its runs) |
| `GET` | `/api/reports/{id}/next-runs` | `200` | `401`, `404` | Returns next 5 occurrences (`utc`, `local`, `timezone`) |
| `POST` | `/api/reports/preview-next-runs` | `200` | `400`, `401` | Live editor preview of next 5 runs before saving |
| `POST` | `/api/reports/{id}/run` | `202` | `401`, `404` | Manual trigger (works even when `active = false`) |
| `GET` | `/api/runs?reportId=&trigger=&status=&from=&to=&page=0&size=20` | `200` | `400`, `401` | Paginated run history, newest first, multi-filter |
| `GET` | `/api/runs/{id}` | `200` | `401`, `404` | Single run detail for polling / modal view |
| `GET` | `/api/runs/{id}/download` | `200` | `401`, `404`, `409` | Streams CSV output (`409` if run not `DONE` or file missing) |
| `GET` | `/api/dlq?page=0&size=20` | `200` | `401` | Paginated dead-lettered failed runs (stretch item) |
| `POST` | `/api/dlq/{runId}/replay` | `202` | `401`, `403`, `404`, `409` | Replays a failed/DLQ run by creating a linked `QUEUED` run |

---

## 7. Multi-Instance Concurrency, Timezones & Queue Choice

### 7.1 Why RabbitMQ (+ Transactional Outbox) vs In-Memory Queue vs DB-Only Job Table?
- **In-memory queue (`@Async` / `BlockingQueue`)**: rejected because jobs vanish on container restart and cannot distribute work across 2+ instances behind a load balancer.
- **DB-only job table**: viable at small scale, works well for single-stack ops, but adds constant polling write amplification when worker count grows and lacks native DLX/TTL backoff queues.
- **RabbitMQ + Transactional Outbox (chosen)**:
  - Durable queues survive restarts.
  - Competing consumers load-balance naturally across 2+ instances.
  - Native dead-letter exchanges (`reports.dlx`) and TTL retry queue (`reports.retry.queue`) cleanly separate retry/DLQ concerns from business logic.
  - **Transactional Outbox** (`app.outbox.enabled=true`) guarantees we never lose a job if RabbitMQ blips during DB commit. Setting `app.outbox.enabled=false` switches to `DirectRabbitPublisher`.

### 7.2 Double-Fencing Against Duplicate Scheduled Runs
1. **Claim lock:** Scheduler executes:
   ```sql
   SELECT * FROM report_definition
   WHERE active = TRUE AND next_run_at <= :now
   ORDER BY next_run_at ASC
   LIMIT :batchSize
   FOR UPDATE SKIP LOCKED
   ```
   Two instances polling at the same millisecond claim disjoint rows without blocking each other.
2. **Database uniqueness fence:** Partial unique index `uq_report_run_scheduled (report_id, scheduled_for) WHERE trigger_type = 'SCHEDULED'` rejects any duplicate scheduled run even under clock skew or misconfigured locks.
3. **Worker idempotency:** Consumer transitions `QUEUED -> RUNNING` atomically via conditional `UPDATE`. Duplicate broker deliveries observe `DONE` (or `file_uploaded_at` / `email_sent_at` already populated) and safely no-op.

### 7.3 Timezone & DST Handling
- Schedules are stored as local intent (`cadence`, `days`, `day_of_month`, `run_time`) + explicit IANA `timezone`.
- `next_run_at` is always computed and stored in UTC using `java.time.ZonedDateTime`:
  - **`Asia/Kolkata` (UTC+05:30):** Fixed offset, `09:00 IST` = `03:30 UTC`.
  - **`Europe/London`:** `09:00` shifts between `09:00 UTC` (GMT winter) and `08:00 UTC` (BST summer).
  - **`America/New_York`:** `09:00` shifts between `14:00 UTC` (EST winter) and `13:00 UTC` (EDT summer).
  - **Spring-forward gap (e.g., `02:30` doesn't exist):** `ZonedDateTime.of(localDate, localTime, zone)` automatically resolves to the next valid instant after the gap (`03:30`).
  - **Fall-back overlap (e.g., `01:30` happens twice):** `ZonedDateTime` picks the earlier offset deterministically, and advancing from `scheduled_for + 1 minute` avoids re-firing the same slot twice.
- **Monthly day cap (`1–28`):** Avoids silent skipping/clamping on February 29–31 and 30-day months.
- **Catch-up policy:** After computing `next_run_at`, we advance strictly past `max(now, scheduledFor)` so a long downtime produces **one** catch-up run rather than flooding users with dozens of stale emails.

---

## 8. Failure Handling, Retry & DLQ

1. **Transient errors** (SMTP timeout, MinIO `503`, temporary DB hiccup):
   - Worker catches exception, records sanitized `last_error`, increments `attempt_count`, resets `status = QUEUED` (if `attempt_count < max_attempts`), and routes message to `reports.retry.queue` (TTL backoff).
   - Because `file_uploaded_at` and `email_sent_at` are recorded independently, a retry after an SMTP timeout skips regenerating/re-uploading the CSV if already stored.
2. **Exhausted retries (`attempt_count >= max_attempts`)**:
   - Worker marks `status = FAILED`, `in_dlq = TRUE`, sets `dlq_reason`, `finished_at = now()`, publishes to `reports.dlq` via DLX, increments `report_runs_dlq_total` metric, and ACKs the original message.
3. **Manual DLQ replay from UI (`POST /api/dlq/{runId}/replay`)**:
   - Marks the original run `in_dlq = FALSE` (preserving its `FAILED` audit record), creates a **new** `report_run` with `replayed_from_run_id = originalId`, `status = QUEUED`, and publishes via the outbox/queue.

---

## 9. Security

- **Stateless JWT (HS256)** signed with env-injected secret (`APP_JWT_SECRET`, ≥256 bits). No secrets committed in repo.
- **RBAC (stretch):**
  - `VIEWER`: read reports, next-runs, run history, download CSV.
  - `MANAGER`: all `VIEWER` permissions + create/edit/delete reports, manual Run now.
  - `ADMIN`: all `MANAGER` permissions + view & replay DLQ.
- **Password hashing:** BCrypt via Spring Security `PasswordEncoder`.
- **CSV formula injection mitigation:** Values starting with `=`, `+`, `-`, `@`, `\t`, `\r` are neutralized with a leading single quote inside CSV cells.
- **No stack traces:** `GlobalExceptionHandler` logs exception server-side and returns clean JSON with safe messages.

---

## 10. Volume, Performance & Trade-Offs

- **Expected Volume:** 200,000+ `sale` rows, 100,000+ `report_run` rows over 12 months.
- **Fast History Queries:** Composite + partial indexes keep `/api/runs` filters fast (verified with `loadtest/k6-reports.js`).
- **Streaming / Chunked CSV Export:** `SaleQueryRepository` streams rows with bounded fetch size (`fetchSize = 1000`) into a temp file/chunked upload stream to MinIO (`5 MiB` multipart part size) so heap stays flat even for large exports.
- **Monthly Partitioning:** Production DDL and migration notes are in `db/partitioning/monthly_partitioning.sql`.
- **Trade-offs Accepted:**
  - *Outbox latency vs reliability:* ~1s relay delay traded for zero lost jobs during DB-to-RabbitMQ blips.
  - *Offset pagination vs keyset:* Spec uses standard `page`/`size`; composite DESC indexes keep early pages fast, while very deep paging (>10k offset) would motivate cursor pagination.
  - *Monthly day capped at 1–28:* Gives up 29th–31st schedules in exchange for deterministic execution every month including February.
  - *Public auth login endpoint:* Added `POST /api/auth/login` (documented delta) so clients can obtain JWTs cleanly without pre-minted tokens.
