# Repeatable seed runner for Windows PowerShell + Docker Compose.
# Loads 220,000 sale rows and 105,000 report_run rows.

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootDir = Split-Path -Parent $ScriptDir

$DbUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "report_app" }
$DbName = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { "scheduled_reports" }

Get-Content "$ScriptDir\seed.sql" -Raw |
  docker compose -f "$RootDir\docker-compose.yml" exec -T postgres psql -U $DbUser -d $DbName
