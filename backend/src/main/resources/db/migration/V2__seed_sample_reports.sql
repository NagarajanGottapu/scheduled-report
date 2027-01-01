-- V2: Sample report definitions spanning India, UK, and US timezones
-- Note: Demo user accounts are seeded programmatically by DataInitializer using env-provided passwords
-- when APP_SEED_DEMO_USERS=true, so no password hashes live in version control.

INSERT INTO report_definition (
    name, type, params, cadence, days, day_of_month, run_time, timezone,
    delivery, recipients, active, next_run_at, owner_id, template_version, created_at, updated_at
)
VALUES
    (
        'Weekly sales by region (IST)',
        'SALES_BY_REGION',
        '{"lastDays":7}',
        'WEEKLY',
        'MON',
        NULL,
        '09:00',
        'Asia/Kolkata',
        'EMAIL',
        'sales-india@example.com',
        TRUE,
        now() + INTERVAL '1 hour',
        'manager',
        1,
        now() - INTERVAL '10 days',
        now() - INTERVAL '10 days'
    ),
    (
        'Daily product revenue (UK)',
        'SALES_BY_PRODUCT',
        '{"lastDays":30}',
        'DAILY',
        NULL,
        NULL,
        '08:30',
        'Europe/London',
        'STORE',
        NULL,
        TRUE,
        now() + INTERVAL '2 hours',
        'manager',
        1,
        now() - INTERVAL '8 days',
        now() - INTERVAL '8 days'
    ),
    (
        'Monthly top customers (US East)',
        'TOP_CUSTOMERS',
        '{"lastDays":30,"limit":25}',
        'MONTHLY',
        NULL,
        1,
        '09:00',
        'America/New_York',
        'EMAIL',
        'exec-us@example.com,revops@example.com',
        TRUE,
        now() + INTERVAL '1 day',
        'admin',
        1,
        now() - INTERVAL '5 days',
        now() - INTERVAL '5 days'
    ),
    (
        'Paused APAC audit snapshot',
        'SALES_BY_REGION',
        '{"lastDays":90,"region":"APAC"}',
        'WEEKLY',
        'FRI',
        NULL,
        '18:00',
        'Asia/Kolkata',
        'STORE',
        NULL,
        FALSE,
        now() + INTERVAL '5 days',
        'manager',
        1,
        now() - INTERVAL '2 days',
        now() - INTERVAL '2 days'
    );
