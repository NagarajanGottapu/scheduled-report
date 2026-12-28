# AWS Deployment & Rollback Plan — Scheduled Report

## 1. Target AWS Architecture

| Layer | AWS Service | Why |
|---|---|---|
| **Edge / TLS / Frontend** | **Amazon S3 + CloudFront** | Serves compiled React SPA globally over HTTPS with immutable hashed assets. |
| **Ingress / Load Balancer** | **Application Load Balancer (ALB)** | TLS termination (ACM), health checks against `/actuator/health`, distributes across 2+ backend tasks in separate AZs. |
| **Compute (API + Scheduler + Worker)** | **Amazon ECS on Fargate** (min 2 tasks across 2 AZs) | Stateless containers; `FOR UPDATE SKIP LOCKED` + partial unique index make multi-task scheduling safe without leader election. |
| **Database** | **Amazon RDS for PostgreSQL 16 (Multi-AZ)** | Automated backups, PITR, Multi-AZ failover, read replica ready for heavy analytics queries. |
| **Message Broker** | **Amazon MQ (RabbitMQ cluster)** | Managed durable RabbitMQ with Multi-AZ standby, native DLX & retry TTL queues. |
| **Object Storage** | **Amazon S3** | Drop-in replacement for MinIO (identical S3 SDK/API — only endpoint/credentials change via env vars!). Lifecycle rule expires old CSVs after 90 days. |
| **Email Delivery** | **Amazon SES** (SMTP interface) | Drop-in replacement for Mailpit via `EmailProvider` SMTP adapter. |
| **Secrets & Config** | **AWS Secrets Manager + SSM Parameter Store** | Injects `APP_JWT_SECRET`, DB password, MQ password, SES credentials at task startup — zero secrets in repo or images. |
| **Observability** | **CloudWatch Logs + Amazon Managed Prometheus / Grafana** | Structured JSON logs, metrics scraping `/actuator/prometheus`, alarms on DLQ depth > 0, HTTP 5xx > 1%, and RDS CPU > 80%. |
| **Container Registry & CI/CD** | **Amazon ECR + GitHub Actions** | GitHub Actions builds, runs unit/PIT/integration tests, pushes immutable SHA-tagged images to ECR. |

---

## 2. Pre-Deployment Checklist

1. Confirm GitHub Actions CI workflow (`.github/workflows/ci.yml`) is green: backend build, unit tests (≥80% JaCoCo line coverage), PIT mutation score (≥60% on service layer), integration tests, frontend build.
2. Verify ECR image tag matches Git commit SHA (never deploy `latest`).
3. Confirm new **Flyway migrations** are **backward-compatible** (expand-and-contract pattern):
   - Add nullable columns / new tables / `CREATE INDEX CONCURRENTLY` first.
   - Never rename or drop columns still referenced by the currently running task revision.
4. Confirm RDS snapshot exists before non-trivial schema changes.
5. Verify AWS Secrets Manager entries exist for the target environment (`staging` or `prod`).

---

## 3. Step-by-Step Deployment (Zero-Downtime Rolling Deploy)

1. **Build & Publish Artifacts (GitHub Actions)**
   - Backend: package Spring Boot JAR → build Docker image `scheduled-report-backend:<git-sha>` → push to ECR.
   - Frontend: `npm run build` with `VITE_API_BASE_URL=/api` → upload `dist/` to S3 bucket with `Cache-Control: immutable` on hashed JS/CSS and `no-cache` on `index.html`.
2. **Staging Smoke Test**
   - Update ECS `staging` service to `<git-sha>`.
   - Verify Flyway migrations succeed cleanly.
   - Run automated smoke checks: `/actuator/health` = `UP`, login returns JWT, create → manual run → CSV download succeeds, scheduled run hits test inbox.
   - Run k6 baseline test confirming p95 `< 200ms` on `/api/runs`.
3. **Production Rolling Deploy**
   - Register new ECS task definition pointing to `scheduled-report-backend:<git-sha>` with:
     - `minimumHealthyPercent: 100`
     - `maximumPercent: 200`
     - `deploymentCircuitBreaker: { enable: true, rollback: true }`
   - Deploy 1st new task; ALB checks `/actuator/health` (`interval=15s, healthyThreshold=2`).
   - Verify new task handles traffic, outbox lag `< 5s`, DLQ depth `0`.
   - ECS shifts remaining task(s) and drains old tasks (`deregistration_delay=30s`) so in-flight HTTP requests and RabbitMQ jobs finish gracefully via `server.shutdown=graceful`.
4. **Invalidate CloudFront** for `/index.html` only.
5. **Post-Deploy Verification (15-min bake window)**
   - Monitor 5xx rate, p95 latency, `report_runs_failed_total`, `report_runs_dlq_total`, `outbox_pending_gauge`.

---

## 4. Rollback Plan

### Trigger Criteria
Initiate rollback immediately if any persist for > 2 minutes:
- `/actuator/health` failing on new tasks or ALB 5xx rate > 1%.
- Unexplained spike in `report_runs_failed_total` or DLQ messages (`> 5`).
- Scheduler stops claiming due reports (`next_run_at` drift > 2 minutes).
- p95 latency on `/api/runs` degrades > 3× baseline.

### Application Rollback (< 3 minutes)
1. **Backend (ECS):**
   - Automatic: ECS deployment circuit breaker rolls back automatically.
   - Manual:
     ```bash
     aws ecs update-service \
       --cluster scheduled-report-prod \
       --service backend-service \
       --task-definition scheduled-report-backend:<previous-good-revision> \
       --force-new-deployment
     ```
2. **Frontend (S3 + CloudFront):**
   - Restore previous `index.html` version from S3 versioning (all prior hashed bundles stay retained) and invalidate CloudFront `/index.html`.

### Database Rollback Strategy
- Expand-and-contract migrations allow immediate app rollback without touching data.
- Avoid destructive `DOWN` migrations in production. If data corruption occurs:
  1. Pause scheduler (`APP_SCHEDULER_ENABLED=false`).
  2. Restore RDS from pre-deploy snapshot / PITR to a **new** instance.
  3. Swap DB secret in Secrets Manager and recycle ECS tasks.
  4. Re-enable scheduler and replay missed runs from the UI / DLQ.

### Queue / DLQ Recovery
- Messages already parked in `reports.dlq` survive rollbacks untouched.
- Once healthy, inspect failed runs in **Run History → Dead Letter Queue** and click **Replay**.
