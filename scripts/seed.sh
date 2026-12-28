#!/usr/bin/env bash
set -euo pipefail

# Repeatable seed runner for Docker Compose PostgreSQL.
# Loads 220,000 sale rows and 105,000 report_run rows.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

if [[ -f "$ROOT_DIR/.env" ]]; then
  set -a
  source "$ROOT_DIR/.env"
  set +a
fi

DB_USER="${POSTGRES_USER:-report_app}"
DB_NAME="${POSTGRES_DB:-scheduled_reports}"

docker compose -f "$ROOT_DIR/docker-compose.yml" exec -T postgres \
  psql -U "$DB_USER" -d "$DB_NAME" < "$SCRIPT_DIR/seed.sql"
