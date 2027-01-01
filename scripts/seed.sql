-- Repeatable seed script for PostgreSQL 16
-- Generates 220,000 `sale` rows and 105,000 `report_run` rows over the past 365 days.
-- Safe to run multiple times: checks existing row counts and skips if already seeded.
-- Pass `-v force=true` to psql if you want to append fresh rows anyway.

\set ON_ERROR_STOP on

DO $$
DECLARE
    v_sale_count BIGINT;
    v_run_count  BIGINT;
    v_report_ids BIGINT[];
    v_report_cnt INT;
BEGIN
    SELECT COUNT(*) INTO v_sale_count FROM sale;
    IF v_sale_count < 200000 THEN
        RAISE NOTICE 'Seeding 220,000 sale rows...';
        INSERT INTO sale (region, product, customer, amount, sold_at)
        SELECT
            (ARRAY['APAC', 'EMEA', 'NA', 'LATAM'])[1 + (g % 4)],
            (ARRAY[
                'CashFlow Pro',
                'Collections AI',
                'Treasury Core',
                'Invoice Sync',
                'AR Analytics',
                'Dispute Hub'
            ])[1 + (g % 6)],
            'Customer-' || LPAD(((g % 1500) + 1)::TEXT, 4, '0'),
            ROUND((150 + ((g * 37) % 14850) + (random() * 99))::NUMERIC, 2),
            now() - ((g % 365) || ' days')::INTERVAL - ((g % 86400) || ' seconds')::INTERVAL
        FROM generate_series(1, 220000) AS g;
        RAISE NOTICE 'Finished seeding sale table.';
    ELSE
        RAISE NOTICE 'sale table already has % rows; skipping.', v_sale_count;
    END IF;

    SELECT ARRAY_AGG(id ORDER BY id) INTO v_report_ids FROM report_definition;
    v_report_cnt := COALESCE(array_length(v_report_ids, 1), 0);

    IF v_report_cnt = 0 THEN
        RAISE EXCEPTION 'No report_definition rows found. Start the backend once so Flyway V2 runs first.';
    END IF;

    SELECT COUNT(*) INTO v_run_count FROM report_run;
    IF v_run_count < 100000 THEN
        RAISE NOTICE 'Seeding 105,000 report_run rows across % reports...', v_report_cnt;
        INSERT INTO report_run (
            report_id,
            trigger_type,
            scheduled_for,
            status,
            row_count,
            file_key,
            last_error,
            attempt_count,
            max_attempts,
            params_snapshot,
            template_version,
            report_type_snapshot,
            report_name_snapshot,
            delivery_snapshot,
            recipients_snapshot,
            timezone_snapshot,
            in_dlq,
            dlq_reason,
            started_at,
            finished_at,
            created_at,
            updated_at
        )
        SELECT
            rd.id,
            CASE WHEN (g % 4) = 0 THEN 'MANUAL' ELSE 'SCHEDULED' END,
            CASE
                WHEN (g % 4) = 0 THEN NULL
                ELSE (now() - INTERVAL '366 days') + (g * INTERVAL '5 minutes')
            END,
            CASE
                WHEN (g % 33) = 0 THEN 'FAILED'
                WHEN (g % 500) = 0 THEN 'QUEUED'
                ELSE 'DONE'
            END,
            CASE WHEN (g % 33) = 0 THEN NULL ELSE 5 + (g % 250) END,
            CASE WHEN (g % 33) = 0 THEN NULL ELSE 'reports/' || rd.id || '/seed-run-' || g || '.csv' END,
            CASE WHEN (g % 33) = 0 THEN 'Simulated SMTP timeout while connecting to mail relay' ELSE NULL END,
            CASE WHEN (g % 33) = 0 THEN 3 ELSE 1 END,
            3,
            rd.params,
            rd.template_version,
            rd.type,
            rd.name,
            rd.delivery,
            rd.recipients,
            rd.timezone,
            CASE WHEN (g % 33) = 0 AND g > 104500 THEN TRUE ELSE FALSE END,
            CASE WHEN (g % 33) = 0 AND g > 104500 THEN 'Exhausted 3 attempts: SMTP timeout' ELSE NULL END,
            (now() - INTERVAL '366 days') + (g * INTERVAL '5 minutes'),
            CASE
                WHEN (g % 500) = 0 THEN NULL
                ELSE (now() - INTERVAL '366 days') + (g * INTERVAL '5 minutes') + INTERVAL '2 seconds'
            END,
            (now() - INTERVAL '366 days') + (g * INTERVAL '5 minutes'),
            (now() - INTERVAL '366 days') + (g * INTERVAL '5 minutes') + INTERVAL '2 seconds'
        FROM generate_series(1, 105000) AS g
        CROSS JOIN LATERAL (
            SELECT * FROM report_definition
            WHERE id = v_report_ids[1 + (g % v_report_cnt)]
        ) rd;
        RAISE NOTICE 'Finished seeding report_run table.';
    ELSE
        RAISE NOTICE 'report_run table already has % rows; skipping.', v_run_count;
    END IF;
END;
$$;

ANALYZE sale;
ANALYZE report_run;
ANALYZE report_definition;

SELECT 'sale' AS table_name, COUNT(*) AS row_count FROM sale
UNION ALL
SELECT 'report_run', COUNT(*) FROM report_run
UNION ALL
SELECT 'report_definition', COUNT(*) FROM report_definition;
