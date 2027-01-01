# AI Engineering Log — Scheduled Report (Project 05)

This log tracks real mistakes or risks caught while building the project with AI assistance and the concrete fixes applied.

---

## 1. Starter Zip Targeted Spring Boot `4.2.0` (Ecosystem Incompatibility)
- **What went wrong:** The starter archive (`demo (2).zip`) used `spring-boot-starter-parent:4.2.0` with the new starter name `spring-boot-starter-webmvc`. Blindly layering PITest, MinIO SDK, JJWT, Flyway, and Jackson 2 annotations on top of Spring Boot 4 risks breaking transitive dependencies and plugin compatibility.
- **How it was caught:** Read `demo/pom.xml` directly from the archive before writing any backend code.
- **What I changed:** Standardized `backend/pom.xml` on **Spring Boot `3.4.5`** with Java 21, keeping full compatibility with `pitest-maven:1.17.1`, `pitest-junit5-plugin:1.2.1`, `jacoco-maven-plugin:0.8.12`, `jjwt:0.12.6`, `minio:8.5.12`, Flyway PostgreSQL, and Testcontainers.

## 2. Hardcoded Demo Credentials Risk in Flyway Seed Migration
- **What went wrong:** A common quick-start pattern embeds BCrypt hashes for `admin`/`manager`/`viewer` directly in `V2__seed_*.sql`, which creates static predictable credentials in version control (even in staging/prod if someone forgets to disable V2).
- **How it was caught:** Reviewed against the spec requirement *"No secrets or keys in the repository. Configuration per environment (dev, staging, prod)."*
- **What I changed:** Removed all password hashes from `V2__seed_sample_reports.sql`. Demo users are created only by `DataInitializer` when `APP_SEED_DEMO_USERS=true` (explicitly `false` in `staging` and `prod` profiles) using environment-injected passwords.

## 3. Re-uploading CSV Files on SMTP Retry
- **What went wrong:** An initial worker design regenerated and re-uploaded the CSV to MinIO on every attempt—even when the failure was an SMTP timeout *after* storage upload had already succeeded.
- **How it was caught:** While designing the fault-injection tests for SMTP timeout vs MinIO 503.
- **What I changed:** Added independent side-effect markers (`file_uploaded_at` and `email_sent_at`) on `report_run`. On retry after SMTP failure, the worker sees `file_uploaded_at != null` and skips re-uploading to MinIO, retrying only the email step. Verified by `FaultInjectionIntegrationTest#smtpTimeoutRetriesWithoutReuploadingStoredCsv`.

## 4. Duplicate Slot Risk on DST Fall-Back & Partitioned `report_run`
- **What went wrong:** Naive `next_run_at` calculation advancing by 1 day from `ZonedDateTime` (instead of strictly past `toInstant() + 60s`) can produce duplicate executions during the autumn DST overlap hour (e.g., `America/New_York` `01:30` occurring twice on 2026-11-01). Similarly, PostgreSQL forbids a `UNIQUE (report_id, scheduled_for)` constraint on a table partitioned by `created_at`.
- **How it was caught:** Writing DST transition unit tests and the monthly partitioning SQL blueprint.
- **What I changed:**
  - `ScheduleCalculator.computeNextRuns` advances the cursor to `nextUtc.plusSeconds(60)` after each slot, verified by `ScheduleCalculatorTest#americaNewYorkHandlesDstFallBackWithoutDuplicateSlot`.
  - Documented the companion unpartitioned `scheduled_slot_lock (report_id, scheduled_for PK)` table in `db/partitioning/monthly_partitioning.sql`.

## 5. SQL Reserved Keyword `trigger` & CSV Formula Injection
- **What went wrong:** The spec data model names the column `trigger`, which is a reserved keyword in PostgreSQL DDL unless quoted everywhere. Also, raw customer/product strings beginning with `=`, `+`, `-`, `@` can trigger formula execution when opened in Excel/Sheets.
- **How it was caught:** During Flyway `V1__init_schema.sql` authoring and CSV renderer security review.
- **What I changed:** Mapped the JPA field `trigger` to SQL column `trigger_type` while keeping the JSON DTO property named `trigger`, and added formula-injection neutralization + RFC 4180 quoting in `CsvReportRenderer.escapeCsv` (covered by unit tests).
