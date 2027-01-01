-- V4: Align day_of_month column type with JPA Integer mapping for Hibernate strict schema validation
ALTER TABLE report_definition
    ALTER COLUMN day_of_month TYPE INTEGER;
