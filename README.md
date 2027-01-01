# Scheduled Report — Growfin Intern Capstone (Project 05)

Solo full-stack implementation using **Spring Boot 3.4 (Java 21)**, **React 18 + TypeScript (Vite)**, **PostgreSQL 16**, **RabbitMQ**, **Mailpit**, and **MinIO**, running **two backend instances behind an Nginx load balancer** to mirror the production specification.

- **Design Doc:** [docs/design.md](docs/design.md)
- **AWS Deployment & Rollback Plan:** [docs/aws-deployment-rollback.md](docs/aws-deployment-rollback.md)
- **AI Engineering Log:** [AI_LOG.md](AI_LOG.md)
- **Monthly Partitioning Blueprint:** [db/partitioning/monthly_partitioning.sql](db/partitioning/monthly_partitioning.sql)

---

## Prerequisites
- **Docker & Docker Compose** (for the full local stack)
- Optional for running tests outside Docker: **Java 21** and **Node 20+**

---

## Quick Start (Fresh Clone)

### 1. Configure local environment variables
```bash
cp .env.example .env
```
Edit `.env` if you want custom local passwords or JWT secret (never commit `.env`).

### 2. Start the full stack (2 backend replicas + LB + frontend + dependencies)
```bash
docker compose up -d --build
```
Wait until `/actuator/health` reports `UP`:
```bash
curl http://localhost:8080/actuator/health
```

**Optional Prometheus + Grafana monitoring profile:**
```bash
docker compose --profile monitoring up -d
```

### 3. Load repeatable seed data (220,000 sales + 105,000 report runs)
- **Linux / macOS / Git Bash:**
  ```bash
  ./scripts/seed.sh
  ```
- **Windows PowerShell:**
  ```powershell
  .\scripts\seed.ps1
  ```

### 4. Open the apps
| Service | URL | Notes |
|---|---|---|
| **React Frontend** | http://localhost:8088 | Login with `admin` / `manager` / `viewer` + passwords from `.env` |
| **API Load Balancer** | http://localhost:8080 | Nginx `least_conn` over `backend-1` & `backend-2` |
| **Mailpit (SMTP Inbox)** | http://localhost:8025 | View scheduled & manual emails with CSV attachments |
| **MinIO Console** | http://localhost:9001 | Credentials from `.env` (`MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD`) |
| **RabbitMQ Management** | http://localhost:15672 | Credentials from `.env` (`RABBITMQ_USER` / `RABBITMQ_PASSWORD`) |
| **Prometheus / Grafana** | http://localhost:9090 / :3000 | Available with `--profile monitoring` |

---

## Running Tests & Quality Gates

### Backend (Unit + Integration + Fault Injection + JaCoCo 80%+ + PIT 60%+)
```bash
cd backend
./mvnw verify
./mvnw org.pitest:pitest-maven:mutationCoverage
```
Reports generated at:
- Coverage: `backend/target/site/jacoco/index.html`
- PIT Mutation: `backend/target/pit-reports/index.html`

### Frontend Build & Deterministic E2E (Playwright)
```bash
cd frontend
npm install
npm run build
npx playwright install chromium
npx playwright test --repeat-each=3
```

### Load Test (k6)
```bash
BASE_URL=http://localhost:8080 USERNAME=admin PASSWORD=change_me_admin_pass k6 run loadtest/k6-reports.js
```

---

## Key Feature Flags (Environment Variables)
| Variable | Default | Purpose |
|---|---|---|
| `APP_OUTBOX_ENABLED` | `true` | `true` = Transactional Outbox relay; `false` = direct RabbitMQ publish |
| `APP_SCHEDULER_ENABLED` | `true` | Toggle scheduler polling per instance |
| `APP_MAIL_PROVIDER` | `smtp` | `smtp` (Mailpit/SES) or `mock` |
| `APP_STORAGE_PROVIDER` | `minio` | `minio` (MinIO/S3), `local` (disk), or `memory` |
| `APP_RUN_MAX_ATTEMPTS` | `3` | Retry limit before marking `FAILED` and routing to DLQ |
| `APP_SEED_DEMO_USERS` | `true` in dev / `false` in staging & prod | Creates local demo accounts from env passwords |

---

## CI/CD (GitHub Actions)
This repository uses **GitHub Actions** ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) instead of Jenkins:
- `backend` job: Java 21, `./mvnw -B verify` (JaCoCo ≥80% line coverage), PIT mutation coverage (≥60% on service layer), uploads HTML/XML reports as artifacts.
- `frontend` job: Node 22, TypeScript check + Vite production build.
- `e2e` job: manual trigger (`workflow_dispatch`) booting Docker Compose and running Playwright `--repeat-each=3`.

---

## Spec Clarifications & Deltas
1. **GitHub Actions instead of Jenkins:** Replaced `Jenkinsfile` with `.github/workflows/ci.yml` per project request, keeping the exact same quality gates (backend build, tests, JaCoCo ≥80%, PIT ≥60%, frontend build, and optional 3× Playwright E2E).
2. **Added `POST /api/auth/login` & `GET /api/auth/me`:** The spec marks only `/actuator/health` public; a login endpoint is necessary so the React app and API tests can acquire JWTs without hardcoding pre-minted tokens.
3. **Added `GET /api/runs/{id}` and `POST /api/reports/preview-next-runs`:** Supports real-time polling on the **Run Now** screen and live next-5-run calculation inside the **Report Editor** using the backend's exact DST-aware `ScheduleCalculator`.
4. **Extended Schema (`timezone`, `template_version`, `*_snapshot`, `file_uploaded_at`, `email_sent_at`, `in_dlq`, `outbox_event`):** Required to support multi-timezone DST correctness, reproducible history, idempotent per-step retries, DLQ UI replay, and transactional outbox reliability.
5. **Column naming (`trigger_type` in SQL, `trigger` in JSON):** Avoids the reserved SQL keyword `TRIGGER` while strictly preserving the API JSON field name `trigger`.
6. **`/actuator/prometheus` exposure:** Exposed for the optional Prometheus monitoring profile; restrict via internal network/security group in production.
