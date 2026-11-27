-- EDC 0.15.0 -> 0.16.0: control-plane store tables.
--
-- Derived from the DDL diff between the upstream tags v0.15.0 and v0.16.0 (edc_transfer_process only;
-- edc_cel_expression is new and created by the schema bootstrapper).
--
-- Every statement is idempotent, so this migration converges from either a 0.15 database or a
-- freshly autocreated 0.16 one.

---- edc_transfer_process ----

-- New in 0.16.0, nullable: no backfill, but the app's query templates reference it unconditionally.
ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS data_address_alias TEXT;

-- 0.16.0 removed the control-plane provisioner, and with it these three columns. Dropping them loses data
-- only if a transfer actually provisioned something; no DSE runtime ships a provisioner, so every row is
-- expected to hold an empty manifest. The check below makes that assumption explicit: if a row holds a
-- non-empty one, the migration stops the runtime from booting instead of silently discarding it.
DO $$
DECLARE
    non_empty_rows BIGINT;
BEGIN
    IF EXISTS (SELECT 1
               FROM information_schema.columns
               WHERE table_name = 'edc_transfer_process'
                 AND column_name = 'resource_manifest'
                 AND table_schema = current_schema()) THEN
        SELECT count(*)
        INTO non_empty_rows
        FROM edc_transfer_process
        WHERE (resource_manifest IS NOT NULL
            AND jsonb_typeof(resource_manifest::jsonb -> 'definitions') = 'array'
            AND jsonb_array_length(resource_manifest::jsonb -> 'definitions') > 0)
           OR (provisioned_resource_set IS NOT NULL
            AND jsonb_typeof(provisioned_resource_set::jsonb -> 'resources') = 'array'
            AND jsonb_array_length(provisioned_resource_set::jsonb -> 'resources') > 0)
           OR (deprovisioned_resources IS NOT NULL
            AND jsonb_typeof(deprovisioned_resources::jsonb) = 'array'
            AND jsonb_array_length(deprovisioned_resources::jsonb) > 0);

        IF non_empty_rows > 0 THEN
            RAISE EXCEPTION 'EDC 0.16 migration refused: % transfer process row(s) hold provisioning data in '
                'resource_manifest / provisioned_resource_set / deprovisioned_resources, which 0.16 drops. '
                'Review them before migrating.', non_empty_rows;
        END IF;
    END IF;
END
$$;

ALTER TABLE edc_transfer_process DROP COLUMN IF EXISTS resource_manifest;
ALTER TABLE edc_transfer_process DROP COLUMN IF EXISTS provisioned_resource_set;
ALTER TABLE edc_transfer_process DROP COLUMN IF EXISTS deprovisioned_resources;
